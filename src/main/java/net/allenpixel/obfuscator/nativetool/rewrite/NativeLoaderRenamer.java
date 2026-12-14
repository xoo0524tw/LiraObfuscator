package net.allenpixel.obfuscator.nativetool.rewrite;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Randomizes the injected native loader's package, class names, method names,
 * packed native resource paths, and native export symbols per build.
 * Mirrors {@link net.allenpixel.obfuscator.vmtool.Renamer} so the final JAR
 * and compiled shared libraries carry zero hardcoded {@code nativeloader} or
 * tool-vendor identifiers.
 */
public final class NativeLoaderRenamer {
    public static final String ORIG_PKG = "net/allenpixel/obfuscator/nativeloader";
    public static final String ORIG_LOADER_CLASS = ORIG_PKG + "/NativeLoader";
    public static final String ORIG_CHACHA_CLASS = ORIG_LOADER_CLASS + "$ChaCha20";

    public static final String ORIG_RES_WIN = ORIG_PKG + "/native_x64_windows.bin";
    public static final String ORIG_RES_WIN_BOOT = ORIG_PKG + "/native_x64_windows_boot.bin";
    public static final String ORIG_RES_LINUX = ORIG_PKG + "/native_x64_linux.bin";
    public static final String ORIG_RES_MACOS = ORIG_PKG + "/native_x64_macos.bin";

    public final String pkg;
    public final String loaderClass;
    public final String chachaClass;

    public final String resWin;
    public final String resWinBoot;
    public final String resLinux;
    public final String resMacos;

    public final String mRegisterNatives0;
    public final String mRegisterNatives1;
    public final String mEnvelope0;
    public final String mReflectLoad;
    public final String mReflectRegister;
    public final String mReflectEnvelope;
    public final String mCapabilityEnvelope;
    public final String mCheckConstructor;

    public final String cCoreRegExport;
    public final String cCoreEnvExport;

    private final Map<String, String> exactMethodMap = new LinkedHashMap<>();
    private final Map<String, String> exactResourceMap = new LinkedHashMap<>();
    private final String[][] orderedClassReplacements;

    public NativeLoaderRenamer(long seed) {
        Random rnd = new Random(seed ^ 0x4E41544C4F414452L);
        Set<String> usedIdents = new HashSet<>();

        String seg1 = uniqueIdent(rnd, 2, 5, true, usedIdents);
        String seg2 = uniqueIdent(rnd, 2, 6, true, usedIdents);
        this.pkg = seg1 + "/" + seg2;

        String loaderSimple = uniqueIdent(rnd, 3, 8, false, usedIdents);
        String chachaSimple = uniqueIdent(rnd, 2, 5, false, usedIdents);
        this.loaderClass = this.pkg + "/" + loaderSimple;
        this.chachaClass = this.loaderClass + "$" + chachaSimple;

        this.resWin = this.pkg + "/" + uniqueIdent(rnd, 4, 10, true, usedIdents) + ".dat";
        this.resWinBoot = this.pkg + "/" + uniqueIdent(rnd, 4, 10, true, usedIdents) + ".dat";
        this.resLinux = this.pkg + "/" + uniqueIdent(rnd, 4, 10, true, usedIdents) + ".dat";
        this.resMacos = this.pkg + "/" + uniqueIdent(rnd, 4, 10, true, usedIdents) + ".dat";

        Set<String> usedMethods = new HashSet<>();
        this.mRegisterNatives0 = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mRegisterNatives1 = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mEnvelope0 = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mReflectLoad = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mReflectRegister = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mReflectEnvelope = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mCapabilityEnvelope = uniqueIdent(rnd, 2, 6, true, usedMethods);
        this.mCheckConstructor = uniqueIdent(rnd, 2, 6, true, usedMethods);

        Set<String> usedExports = new HashSet<>();
        this.cCoreRegExport = uniqueIdent(rnd, 5, 10, true, usedExports);
        this.cCoreEnvExport = uniqueIdent(rnd, 5, 10, true, usedExports);

        exactMethodMap.put("registerNatives0", mRegisterNatives0);
        exactMethodMap.put("registerNatives1", mRegisterNatives1);
        exactMethodMap.put("envelope0", mEnvelope0);
        exactMethodMap.put("reflectLoad", mReflectLoad);
        exactMethodMap.put("reflectRegister", mReflectRegister);
        exactMethodMap.put("reflectEnvelope", mReflectEnvelope);
        exactMethodMap.put("capabilityEnvelope", mCapabilityEnvelope);
        exactMethodMap.put("checkConstructor", mCheckConstructor);

        exactResourceMap.put("/" + ORIG_RES_WIN, "/" + resWin);
        exactResourceMap.put("/" + ORIG_RES_WIN_BOOT, "/" + resWinBoot);
        exactResourceMap.put("/" + ORIG_RES_LINUX, "/" + resLinux);
        exactResourceMap.put("/" + ORIG_RES_MACOS, "/" + resMacos);

        List<String[]> pairs = new ArrayList<>();
        pairs.add(new String[]{ORIG_CHACHA_CLASS, chachaClass});
        pairs.add(new String[]{ORIG_LOADER_CLASS, loaderClass});
        pairs.sort((a, b) -> b[0].length() - a[0].length());
        this.orderedClassReplacements = pairs.toArray(new String[0][]);
    }

    public String resourcePathFor(String target) {
        if (target.startsWith("windows")) return resWin;
        if (target.startsWith("macos")) return resMacos;
        if (target.startsWith("linux")) return resLinux;
        throw new IllegalArgumentException("Unsupported target: " + target);
    }

    public String reflectResourcePathFor(String target) {
        return target.startsWith("windows") ? resWinBoot : null;
    }

    public String renameEntryName(String entry) {
        if (entry.equals(ORIG_LOADER_CLASS + ".class")) return loaderClass + ".class";
        if (entry.equals(ORIG_CHACHA_CLASS + ".class")) return chachaClass + ".class";
        if (entry.startsWith(ORIG_LOADER_CLASS + "$") && entry.endsWith(".class")) {
            return loaderClass + entry.substring(ORIG_LOADER_CLASS.length());
        }
        return entry;
    }

    /** Rewrites one of the injected loader classes (NativeLoader / ChaCha20). */
    public byte[] renameLoaderClass(byte[] clsBytes) {
        ClassFile cf = ClassReader.parse(clsBytes);
        for (Cp e : cf.cp) {
            if (e != null && e.tag == Cp.UTF8) {
                e.utf = rewriteLoaderUtf8(e.utf);
            }
        }
        return ClassWriter.write(cf);
    }

    private byte[] rewriteLoaderUtf8(byte[] utf) {
        String s = new String(utf, StandardCharsets.ISO_8859_1);
        String exactRes = exactResourceMap.get(s);
        if (exactRes != null) return exactRes.getBytes(StandardCharsets.ISO_8859_1);
        String exactMethod = exactMethodMap.get(s);
        if (exactMethod != null) return exactMethod.getBytes(StandardCharsets.ISO_8859_1);
        boolean changed = false;
        for (String[] kv : orderedClassReplacements) {
            if (s.contains(kv[0])) {
                s = s.replace(kv[0], kv[1]);
                changed = true;
            }
        }
        return changed ? s.getBytes(StandardCharsets.ISO_8859_1) : utf;
    }

    /**
     * Rewrites any references to {@code net/allenpixel/obfuscator/nativeloader/NativeLoader}
     * already present in a user or VM-generated class (such as CoreHardening envelope probes,
     * CodePoolGen envelope coupling, or NativeSemantics constructor checks).
     * Returns {@code true} if the class was modified.
     */
    public boolean remapReferences(ClassFile cf) {
        boolean found = false;
        int origClassCpIdx = -1;
        for (int i = 1; i < cf.cp.size(); i++) {
            Cp e = cf.cp.get(i);
            if (e != null && e.tag == Cp.CLASS) {
                String cname = cf.cp.get(e.i1).utf8Text();
                if (ORIG_LOADER_CLASS.equals(cname)) {
                    origClassCpIdx = i;
                    found = true;
                    break;
                }
            }
        }
        if (!found) return false;

        Map<Integer, Integer> newNatCache = new HashMap<>();
        for (int i = 1; i < cf.cp.size(); i++) {
            Cp e = cf.cp.get(i);
            if (e != null && (e.tag == Cp.METHODREF || e.tag == Cp.IFACEMETHODREF) && e.i1 == origClassCpIdx) {
                Cp nat = cf.cp.get(e.i2);
                if (nat != null && nat.tag == Cp.NAMEANDTYPE) {
                    String mname = cf.cp.get(nat.i1).utf8Text();
                    String mapped = exactMethodMap.get(mname);
                    if (mapped != null) {
                        int oldNatIdx = e.i2;
                        Integer cached = newNatCache.get(oldNatIdx);
                        if (cached == null) {
                            int newNameUtf = cf.addUtf8(mapped);
                            cached = cf.addNameAndType(newNameUtf, nat.i2);
                            newNatCache.put(oldNatIdx, cached);
                        }
                        e.i2 = cached;
                    }
                }
            }
        }

        // Update the CLASS entry's UTF8 safely (allocate a fresh UTF8 so unrelated constants stay untouched)
        int newClassUtf = cf.addUtf8(loaderClass);
        for (int i = 1; i < cf.cp.size(); i++) {
            Cp e = cf.cp.get(i);
            if (e != null && e.tag == Cp.CLASS && ORIG_LOADER_CLASS.equals(cf.cp.get(e.i1).utf8Text())) {
                e.i1 = newClassUtf;
            }
        }
        return true;
    }

    public Map<String, String> methodReceiptMap() {
        return new LinkedHashMap<>(exactMethodMap);
    }

    private static String uniqueIdent(Random rnd, int min, int max, boolean lowerFirst, Set<String> used) {
        for (int attempt = 0; attempt < 1024; attempt++) {
            String candidate = randIdent(rnd, min, max, lowerFirst);
            if (used.add(candidate)) return candidate;
        }
        throw new IllegalStateException("Exhausted random identifier attempts");
    }

    private static String randIdent(Random rnd, int min, int max, boolean lowerFirst) {
        int len = min + rnd.nextInt(max - min + 1);
        StringBuilder b = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            int c = rnd.nextInt(62);
            char ch = c < 26 ? (char) ('a' + c) : c < 52 ? (char) ('A' + c - 26) : (char) ('0' + c - 52);
            if (i == 0 && (lowerFirst || (ch >= '0' && ch <= '9'))) ch = (char) ('a' + rnd.nextInt(26));
            b.append(ch);
        }
        return b.toString();
    }
}
