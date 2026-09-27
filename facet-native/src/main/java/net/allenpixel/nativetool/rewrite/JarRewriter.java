package net.allenpixel.nativetool.rewrite;

import net.allenpixel.nativetool.classfile.Cp;
import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassReader;
import net.allenpixel.nativetool.gen.CEmitter;
import net.allenpixel.nativetool.serialize.Conversion;
import net.allenpixel.nativetool.serialize.Serializer;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Reads the input jar, selects and converts methods to ACC_NATIVE, rebuilds clinit
 * (straight-line: ldc_w class; invokestatic NativeLoader.registerNatives0; [invokestatic
 * clinit proxy]; return — no branch targets, so no StackMapTable is needed), and writes
 * the output jar. Loader classes and the native blob are added later by {@link #addToJar}.
 */
public final class JarRewriter {
    public static final String LOADER_PKG = "net/allenpixel/nativeloader";
    private static final String PROXY_NAME = "__fnj_clinit__";
    private static final int ACC_BRIDGE = 0x0040, ACC_SYNTHETIC = 0x1000;

    public static final class Stats {
        public int classesScanned, classesConverted, methodsConverted;
        public final List<String> skipReasons = new ArrayList<>();
    }

    private final Conversion conv = new Conversion();
    private final List<CEmitter.ClassRec> classRecs = new ArrayList<>();
    private final Stats stats = new Stats();
    private final List<String> excludes;

    public JarRewriter(List<String> excludes) { this.excludes = excludes; }

    public Stats stats() { return stats; }
    public Conversion conversion() { return conv; }
    public List<CEmitter.ClassRec> classRecs() { return classRecs; }

    public void run(String inJar, String outJar) throws Exception {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (JarFile jf = new JarFile(inJar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                if (je.isDirectory()) { out.put(je.getName(), new byte[0]); continue; }
                byte[] data = readAll(jf.getInputStream(je));
                String n = je.getName();
                if (n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA"))) continue;
                if (n.endsWith(".class") && !n.startsWith(LOADER_PKG + "/")) {
                    ClassFile cf = ClassReader.parse(data);
                    stats.classesScanned++;
                    CEmitter.ClassRec rec = process(cf);
                    if (rec != null) {
                        stats.classesConverted++;
                        data = net.allenpixel.nativetool.classfile.ClassWriter.write(cf);
                    }
                }
                out.put(n, data);
            }
        }
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(outJar))) {
            for (Map.Entry<String, byte[]> e : out.entrySet()) {
                jos.putNextEntry(new JarEntry(e.getKey()));
                jos.write(e.getValue());
                jos.closeEntry();
            }
        }
    }

    /** Adds post-compile artifacts (loader classes and the packed native blob) into the jar. */
    public static void addToJar(String jar, Map<String, byte[]> extra) throws Exception {
        Map<String, byte[]> all = new LinkedHashMap<>();
        try (JarFile jf = new JarFile(jar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                if (!je.isDirectory()) all.put(je.getName(), readAll(jf.getInputStream(je)));
            }
        }
        all.putAll(extra);
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jar))) {
            for (Map.Entry<String, byte[]> e : all.entrySet()) {
                jos.putNextEntry(new JarEntry(e.getKey()));
                jos.write(e.getValue());
                jos.closeEntry();
            }
        }
    }

    private CEmitter.ClassRec process(ClassFile cf) {
        String name = cf.className();
        if (cf.isInterface() || name.startsWith(LOADER_PKG)) return null;
        for (String ex : excludes) if (name.startsWith(ex)) return null;

        Serializer ser = new Serializer(conv, cf.cp.size());
        List<Object[]> accepted = new ArrayList<>();   // {Member, nameStr, descStr, defIdx}

        for (ClassFile.Member m : cf.methods) {
            String mn = m.name(cf);
            if (mn.equals("<clinit>") || !eligible(cf, m)) continue;
            int defIdx = ser.nextDefIndex();
            String r = ser.scan(cf, m, m.code);
            if (r != null) { stats.skipReasons.add(name + "." + mn + ": " + r); continue; }
            Integer[] d = conv.methodDefs.get(defIdx);
            accepted.add(new Object[]{m, d[1], d[2], defIdx});
        }

        ClassFile.Member clinit = findClinit(cf);
        int proxyDef = -1;
        if (clinit != null && clinit.code != null) {
            proxyDef = ser.nextDefIndex();
            String r = ser.scan(cf, clinit, clinit.code);
            if (r != null) {
                stats.skipReasons.add(name + ": class dropped, clinit unsupported: " + r);
                return null;
            }
        }
        if (accepted.isEmpty() && proxyDef < 0) return null;

        int remapBase = conv.remaps.size();
        for (int v : ser.remap) conv.remaps.add(v);

        CEmitter.ClassRec rec = new CEmitter.ClassRec();
        rec.nameStr = conv.str.add(cf.utfOfClass(cf.thisClass));
        rec.remapBase = remapBase;

        // transform accepted regular methods
        for (Object[] a : accepted) {
            ClassFile.Member m = (ClassFile.Member) a[0];
            m.access |= ClassFile.ACC_NATIVE;
            stripCode(m);
            rec.natives.add(new Integer[]{(Integer) a[1], (Integer) a[2], (Integer) a[3]});
            stats.methodsConverted++;
        }

        // rebuild clinit with a native proxy for its old body
        if (proxyDef >= 0) {
            String pn = PROXY_NAME;
            while (cf.findMethod(pn, "()V") != null) pn += "_";
            int proxyNameUtf = cf.addUtf8(pn);
            int proxyDescUtf = cf.addUtf8("()V");
            ClassFile.Member proxy = new ClassFile.Member();
            proxy.access = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_NATIVE;
            proxy.nameIdx = proxyNameUtf;
            proxy.descIdx = proxyDescUtf;
            cf.methods.add(proxy);
            int proxyRef = cf.addMemberRef(Cp.METHODREF, cf.thisClass, proxyNameUtf, proxyDescUtf);
            rec.natives.add(new Integer[]{conv.str.add(cf.cp.get(proxyNameUtf).utf),
                    conv.str.add(cf.cp.get(proxyDescUtf).utf), proxyDef});
            stats.methodsConverted++;
            rebuildClinit(cf, clinit, registerLoaderRef(cf), proxyRef);
        } else if (clinit != null) {
            // clinit exists without a native proxy body — just add the registration call
            rebuildClinit(cf, clinit, registerLoaderRef(cf), -1);
        } else {
            // no clinit in the original class — create one so registration happens before first use
            ClassFile.Member c = new ClassFile.Member();
            c.access = ClassFile.ACC_STATIC;
            c.nameIdx = cf.addUtf8("<clinit>");
            c.descIdx = cf.addUtf8("()V");
            cf.methods.add(c);
            rebuildClinit(cf, c, registerLoaderRef(cf), -1);
        }

        classRecs.add(rec);
        return rec;
    }

    private void rebuildClinit(ClassFile cf, ClassFile.Member clinit, int mref, int proxyRef) {
        ByteArrayOutputStream code = new ByteArrayOutputStream(12);
        code.write(0x13); code.write((cf.thisClass >> 8) & 0xFF); code.write(cf.thisClass & 0xFF);
        code.write(0xB8); code.write((mref >> 8) & 0xFF); code.write(mref & 0xFF);
        if (proxyRef > 0) { code.write(0xB8); code.write((proxyRef >> 8) & 0xFF); code.write(proxyRef & 0xFF); }
        code.write(0xB1);
        ClassFile.CodeAttr c = new ClassFile.CodeAttr();
        c.maxStack = 2;
        c.maxLocals = 0;
        c.code = code.toByteArray();
        clinit.code = c;
        int codeName = cf.addUtf8("Code");
        clinit.attributes.clear();
        clinit.attributes.add(new ClassFile.Attr(codeName, new byte[0], "Code"));
    }

    private boolean eligible(ClassFile cf, ClassFile.Member m) {
        if (m.code == null) return false;
        String n = m.name(cf);
        if (n.equals("<init>") || n.equals("<clinit>")) return false;
        int a = m.access;
        if ((a & (ClassFile.ACC_NATIVE | ClassFile.ACC_ABSTRACT | ACC_BRIDGE | ACC_SYNTHETIC)) != 0) return false;
        if (m.code.maxStack > 254 || m.code.maxLocals > 254) return false;
        return true;
    }

    private ClassFile.Member findClinit(ClassFile cf) {
        for (ClassFile.Member m : cf.methods) if (m.name(cf).equals("<clinit>")) return m;
        return null;
    }

    private int registerLoaderRef(ClassFile cf) {
        int cls = cf.addClassRef(cf.addUtf8(CEmitter.LOADER_CLASS));
        return cf.addMemberRef(Cp.METHODREF, cls, cf.addUtf8("registerNatives0"), cf.addUtf8("(Ljava/lang/Class;)V"));
    }

    private static void stripCode(ClassFile.Member m) {
        m.access |= ClassFile.ACC_NATIVE;
        m.attributes.removeIf(a -> "Code".equals(a.name));
        m.code = null;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }
}
