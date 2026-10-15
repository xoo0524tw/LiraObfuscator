package net.allenpixel.nativetool.classfile;

import net.allenpixel.nativetool.CapabilityRejected;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;

/** Validate the original operand/local slots before stripping Code or lifting it. */
public final class BytecodeGuard {
    private BytecodeGuard() {}
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();
    private static List<URL> dependencies = List.of();
    public static void dependencies(String classpath) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : classpath.split(java.io.File.pathSeparator)) {
            if (entry.isEmpty()) continue;
            if (entry.endsWith("*")) {
                Path dir = Paths.get(entry.substring(0,entry.length()-1));
                try (var files = Files.list(dir)) { for (Path path : files.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) urls.add(path.toUri().toURL()); }
            } else {
                Path path = Paths.get(entry);
                if (!Files.exists(path)) throw new IllegalArgumentException("Missing verifier dependency: "+path);
                urls.add(path.toUri().toURL());
            }
        }
        dependencies = List.copyOf(urls);
    }
    public static Scope input(String path) throws Exception { return new Scope(Paths.get(path)); }
    /** Link generated Java bodies before publishing; never initialize candidate classes. */
    public static void verifyCandidate(Path jar,Collection<String> owners) throws Exception {
        try(Scope scope=input(jar.toString())) {
            for(String owner:owners) {
                try { scope.verify(owner); }
                catch(LinkageError | ClassNotFoundException e) {
                    throw new IllegalStateException("Generated candidate failed JVM verification: "+owner,e);
                }
            }
        }
    }
    /** Keep the original verifier's reference types when extracting single-op helpers.
     * In particular, a protected superclass field can require a caller-subclass receiver. */
    public static Frame<BasicValue>[] referenceFrames(ClassNode owner,MethodNode method) throws AnalyzerException {
        List<org.objectweb.asm.Type> interfaces=new ArrayList<>();
        for(String name:owner.interfaces)interfaces.add(org.objectweb.asm.Type.getObjectType(name));
        SimpleVerifier verifier=new SimpleVerifier(org.objectweb.asm.Type.getObjectType(owner.name),
                owner.superName==null ? null : org.objectweb.asm.Type.getObjectType(owner.superName),
                interfaces,(owner.access & org.objectweb.asm.Opcodes.ACC_INTERFACE)!=0);
        Scope scope=CURRENT.get();
        if(scope==null)throw new IllegalStateException("Missing input context for receiver analysis");
        verifier.setClassLoader(scope.loader);
        return new Analyzer<>(verifier).analyze(owner.name,method);
    }
    public static final class Scope implements AutoCloseable {
    /** R9: best-effort member metadata without initializing anything. Returns
     *  null when the owner or its signature types are unavailable (e.g. an
     *  optional dependency absent at conversion); callers fall back to the
     *  symbolic owner for the receiver cast. */
    public static Boolean isProtectedMember(String ownerInternal, String name, String desc, boolean field) {
        Scope scope = CURRENT.get();
        if (scope == null) return null;
        try {
            Class<?> owner = Class.forName(ownerInternal.replace('/', '.'), false, scope.loader);
            if (field) {
                try {
                    return java.lang.reflect.Modifier.isProtected(owner.getDeclaredField(name).getModifiers());
                } catch (NoSuchFieldException e) {
                    return null;
                }
            }
            List<Class<?>> params = new ArrayList<>();
            int i = 1;
            while (desc.charAt(i) != ')') {
                char c = desc.charAt(i);
                if (c == 'L') {
                    int e = desc.indexOf(';', i);
                    params.add(Class.forName(desc.substring(i + 1, e).replace('/', '.'), false, scope.loader));
                    i = e + 1;
                } else if (c == '[') {
                    int j = i;
                    while (desc.charAt(j) == '[') j++;
                    if (desc.charAt(j) == 'L') {
                        int e = desc.indexOf(';', j);
                        params.add(Class.forName(desc.substring(i, e + 1).replace('/', '.'), false, scope.loader));
                        i = e + 1;
                    } else {
                        params.add(arrayPrimitive(desc.substring(i, j + 1)));
                        i = j + 1;
                    }
                } else {
                    params.add(primitive(c));
                    i++;
                }
            }
            try {
                java.lang.reflect.Method m = owner.getDeclaredMethod(name, params.toArray(new Class<?>[0]));
                return java.lang.reflect.Modifier.isProtected(m.getModifiers());
            } catch (NoSuchMethodException e) {
                return null;
            }
        } catch (LinkageError | ClassNotFoundException e) {
            return null;
        }
    }

    private static Class<?> primitive(char c) {
        switch (c) {
            case 'Z': return boolean.class;
            case 'B': return byte.class;
            case 'C': return char.class;
            case 'S': return short.class;
            case 'I': return int.class;
            case 'J': return long.class;
            case 'F': return float.class;
            case 'D': return double.class;
            case 'V': return void.class;
            default: throw new IllegalArgumentException("bad primitive " + c);
        }
    }

    private static Class<?> arrayPrimitive(String desc) throws ClassNotFoundException {
        int dims = 0;
        while (desc.charAt(dims) == '[') dims++;
        Class<?> base = primitive(desc.charAt(dims));
        for (int k = 0; k < dims; k++) base = java.lang.reflect.Array.newInstance(base, 0).getClass();
        return base;
    }
        private final URLClassLoader loader;
        private final Set<String> verified = new HashSet<>();
        private final Scope previous = CURRENT.get();
        private Scope(Path input) throws Exception {
            List<URL> urls = new ArrayList<>(); urls.add(input.toUri().toURL()); urls.addAll(dependencies);
            loader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
            CURRENT.set(this);
        }
        public void close() throws java.io.IOException { CURRENT.set(previous); loader.close(); }
        private void verify(String owner) throws ClassNotFoundException {
            if (verified.contains(owner)) return;
            Class<?> cls = Class.forName(owner.replace('/','.'), false, loader);
            // Reflection triggers JVM linking/verification, without executing <clinit>.
            cls.getDeclaredMethods(); cls.getDeclaredConstructors();
            verified.add(owner);
        }
    }

    public static void verify(ClassFile cf, ClassFile.Member member, String backend) {
        if (member.code == null) return;
        String identity = cf.className() + "#" + member.name(cf) + "#" + member.desc(cf);
        if (backend.equals("native") && (member.code.maxStack > 256 || member.code.maxLocals > 256))
            throw new CapabilityRejected(backend, identity, "SLOT_LIMIT", "native stack/locals exceed 256 slots");
        try {
            Scope scope = CURRENT.get();
            if (scope != null) scope.verify(cf.className());
            ClassNode owner = new ClassNode();
            new ClassReader(ClassWriter.write(cf)).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            MethodNode method = owner.methods.stream().filter(m -> m.name.equals(member.name(cf)) && m.desc.equals(member.desc(cf))).findFirst().orElseThrow();
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode)insn;
                if ((call.owner.equals("java/lang/invoke/MethodHandles") && call.name.equals("lookup"))
                        || (call.owner.equals("java/lang/Class") && (call.name.equals("forName") || call.name.equals("getClassLoader") || call.name.equals("newInstance")))
                        || (call.owner.equals("java/lang/reflect/Method") && call.name.equals("invoke"))
                        || (call.owner.equals("java/lang/reflect/Constructor") && call.name.equals("newInstance"))
                        || callerSensitive(call))
                    throw new CapabilityRejected(backend, identity, "CALLER_SENSITIVE", "caller/Lookup identity cannot be preserved for " + call.owner + "." + call.name);
            }
            for (TryCatchBlockNode h : method.tryCatchBlocks) {
                int start = method.instructions.indexOf(h.start), end = method.instructions.indexOf(h.end);
                if (start < 0 || end <= start || method.instructions.indexOf(h.handler) < 0)
                    throw new IllegalArgumentException("invalid exception table");
            }
            Analyzer<BasicValue> analyzer = new Analyzer<>(new BasicVerifier());
            for (Frame<BasicValue> frame : analyzer.analyze(owner.name, method)) {
                if (frame == null) continue;
                int slots = 0;
                for (int i = 0; i < frame.getStackSize(); i++) slots += frame.getStack(i).getSize();
                if (slots > member.code.maxStack) throw new IllegalArgumentException("maxStack smaller than live slots");
            }
        } catch (CapabilityRejected e) {
            throw e;
        } catch (VerifyError | ClassFormatError e) {
            throw new CapabilityRejected(backend, identity, "INVALID_BYTECODE", e.toString());
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            throw new IllegalStateException("Verifier dependency unavailable for "+identity+"; supply --classpath", e);
        } catch (AnalyzerException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new CapabilityRejected(backend, identity, "INVALID_BYTECODE", e.toString());
        }
    }
    private static boolean callerSensitive(MethodInsnNode call) {
        if (!(call.owner.startsWith("java/") || call.owner.startsWith("javax/") || call.owner.startsWith("sun/") || call.owner.startsWith("jdk/"))) return false;
        try {
            Class<?> cls = Class.forName(call.owner.replace('/','.'), false, ClassLoader.getPlatformClassLoader());
            while (cls != null) {
                for (java.lang.reflect.Method method : cls.getDeclaredMethods()) {
                    if (!method.getName().equals(call.name) || !org.objectweb.asm.Type.getMethodDescriptor(method).equals(call.desc)) continue;
                    for (java.lang.annotation.Annotation annotation : method.getDeclaredAnnotations()) {
                        String name = annotation.annotationType().getName();
                        if (name.equals("jdk.internal.reflect.CallerSensitive") || name.equals("sun.reflect.CallerSensitive")) return true;
                    }
                }
                cls = cls.getSuperclass();
            }
        } catch (ClassNotFoundException ignored) {
            // APIs absent from the tool JDK still undergo linkage checks and runtime corpus.
        }
        return false;
    }
}
