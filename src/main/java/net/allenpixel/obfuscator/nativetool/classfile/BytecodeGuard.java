package net.allenpixel.obfuscator.nativetool.classfile;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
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
    /** The original verifier's static receiver type (internal name, or an array
     *  descriptor) at each requested instruction pc of the original method body.
     *  This is analysis evidence, NOT a legal checkcast target: an inferred subtype
     *  may be inaccessible to the caller. Bridge casts use declaringAwareReceiver.
     *  A null
     *  entry means no usable type for that pc (unreachable frame, null-only receiver,
     *  symbolic-owner assignability failed, or a class the analysis must load is
     *  absent); the caller then falls back to declaring-member metadata. Returns
     *  null when the analysis cannot run at all. Resolution never initializes any
     *  class, and loading failures are contained per pc so absent optional
     *  dependencies (R6) never fail the conversion here. */
    public static String[] verifierReceivers(ClassFile cf, ClassFile.Member member, int[] pcs) {
        Scope scope = CURRENT.get();
        if (scope == null || pcs.length == 0 || member.code == null) return null;
        try {
            ClassNode owner = new ClassNode();
            new ClassReader(ClassWriter.write(cf)).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            MethodNode method = null;
            for (MethodNode candidate : owner.methods)
                if (candidate.name.equals(member.name(cf)) && candidate.desc.equals(member.desc(cf))) { method = candidate; break; }
            if (method == null) return null;
            int[] asmByPc = asmIndexByPc(method.instructions, member.code.code);
            if (asmByPc == null) return null;
            Frame<BasicValue>[] frames = referenceFrames(owner, method);
            byte[] code = member.code.code;
            String[] out = new String[pcs.length];
            for (int i = 0; i < pcs.length; i++) {
                int pc = pcs[i];
                if (pc < 0 || pc >= asmByPc.length || asmByPc[pc] < 0) continue;
                int above;   // ASM frames count values, including category-2 values once.
                int op = code[pc] & 0xFF;
                if (op == 0xB4) above = 1;                              // getfield:  [recv]
                else if (op == 0xB5) above = 2;                         // putfield: [recv, value]
                else if (op == 0xB6 || op == 0xB9)
                    above = 1 + org.objectweb.asm.Type.getArgumentTypes(refDesc(cf, code, pc)).length;
                else continue;
                Frame<BasicValue> frame = frames[asmByPc[pc]];
                if (frame == null) continue;
                int top = frame.getStackSize();
                if (top < above) continue;
                BasicValue value = frame.getStack(top - above);
                if (value == null || value == BasicValue.UNINITIALIZED_VALUE) continue;
                org.objectweb.asm.Type type = value.getType();
                if (type == null || BasicInterpreter.NULL_TYPE.equals(type)) continue;
                String descriptor = type.getDescriptor();
                String internal = descriptor.charAt(0) == 'L'
                        ? descriptor.substring(1, descriptor.length() - 1) : descriptor;
                // The recorded type must satisfy the verifier's own constraint at the
                // site (receiver assignable to the symbolic owner) or the bridge body
                // would not verify; a too-wide merged type falls back to metadata.
                if (!receiverAssignable(scope, internal, refOwner(cf, code, pc))) continue;
                out[i] = internal;
            }
            return out;
        } catch (Exception | LinkageError analysisUnavailable) {
            return null;
        }
    }

    /** Pick the erased-bridge
     *  receiver from the actual declaring member rather than the protected modifier.
     *  A same-package declaring class keeps the symbolic owner (R10a: any receiver
     *  shape is legal there, so narrowing to the caller would be a ClassCastException
     *  regression); a cross-package protected member reached by a subclass caller
     *  needs the caller shape to satisfy the JVM's restricted protected check
     *  (R9/R10b). Runtime packages compare both package names and defining loaders.
     *  Returns null when the declaring member cannot
     *  be resolved without loading absent optional types; the caller then keeps the
     *  symbolic owner so laziness (R6) is preserved. */
    public static String declaringAwareReceiver(String callerInternal, String ownerInternal,
                                                String name, String desc, boolean field) {
        Scope scope = CURRENT.get();
        if (scope == null) return null;
        try {
            Class<?> owner = Class.forName(ownerInternal.replace('/', '.'), false, scope.loader);
            Class<?> declaring = null;
            int modifiers = 0;
            for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
                // Read descriptors without reflection's eager loading of unrelated
                // field/parameter/return classes (R6 optional signatures).
                ClassNode metadata = new ClassNode();
                try (var stream = c.getResourceAsStream("/" + c.getName().replace('.', '/') + ".class")) {
                    if (stream == null) return null;
                    new ClassReader(stream).accept(metadata, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
                if (field) {
                    for (FieldNode f : metadata.fields)
                        if (f.name.equals(name) && f.desc.equals(desc)) {
                            declaring = c; modifiers = f.access; break;
                        }
                } else {
                    for (MethodNode m : metadata.methods)
                        if (m.name.equals(name) && m.desc.equals(desc)) {
                            declaring = c; modifiers = m.access; break;
                        }
                }
                if (declaring != null) break;
            }
            // Interface members are never protected; unresolved (e.g. inherited through
            // an interface default) or non-protected members keep the symbolic owner.
            if (declaring == null || !java.lang.reflect.Modifier.isProtected(modifiers)) return ownerInternal;
            Class<?> caller = Class.forName(callerInternal.replace('/', '.'), false, scope.loader);
            if (declaring.getPackageName().equals(caller.getPackageName())
                    && declaring.getClassLoader() == caller.getClassLoader()) return ownerInternal;
            boolean callerShape = declaring.isAssignableFrom(caller) && owner.isAssignableFrom(caller);
            return callerShape ? callerInternal : ownerInternal;
        } catch (LinkageError | ClassNotFoundException | java.io.IOException unresolved) {
            return null;
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private static String refOwner(ClassFile cf, byte[] code, int pc) {
        Cp ref = cf.cp.get(u2(code, pc + 1));
        return cf.cp.get(cf.cp.get(ref.i1).i1).utf8Text();
    }

    private static String refDesc(ClassFile cf, byte[] code, int pc) {
        Cp ref = cf.cp.get(u2(code, pc + 1));
        return cf.cp.get(cf.cp.get(ref.i2).i2).utf8Text();
    }

    private static int u2(byte[] code, int p) {
        return ((code[p] & 0xFF) << 8) | (code[p + 1] & 0xFF);
    }

    private static int s4(byte[] c, int p) {
        return ((c[p] & 0xFF) << 24) | ((c[p + 1] & 0xFF) << 16) | ((c[p + 2] & 0xFF) << 8) | (c[p + 3] & 0xFF);
    }

    private static boolean receiverAssignable(Scope scope, String internal, String ownerInternal) {
        if (internal.equals(ownerInternal)) return true;
        try {
            Class<?> owner = Class.forName(ownerInternal.replace('/', '.'), false, scope.loader);
            Class<?> type = Class.forName(internal.replace('/', '.'), false, scope.loader);
            return owner.isAssignableFrom(type);
        } catch (LinkageError | ClassNotFoundException unresolved) {
            return false;
        }
    }

    /** Maps every raw instruction pc to its ASM instruction-list index, cross-checking
     *  the normalized opcode of each decoded instruction; null when the streams
     *  disagree, so the caller falls back instead of trusting a mismatched index.
     *  Normalization mirrors vmtool's Bytecode.decode (implicit and WIDE forms,
     *  ldc_w/goto_w) and ASM's own (LDC, GOTO), so both views stay comparable. */
    private static int[] asmIndexByPc(InsnList list, byte[] code) {
        AbstractInsnNode[] nodes = list.toArray();
        int[] byPc = new int[code.length];
        java.util.Arrays.fill(byPc, -1);
        int n = 0, pc = 0;
        while (pc < code.length) {
            int raw = code[pc] & 0xFF;
            int op = raw, size;
            if (raw >= 0x1A && raw <= 0x2D) { op = 0x15 + ((raw - 0x1A) >> 2); size = 1; }
            else if (raw >= 0x3B && raw <= 0x4E) { op = 0x36 + ((raw - 0x3B) >> 2); size = 1; }
            else switch (raw) {
                case 0xC4: {                                   // wide
                    int sub = code[pc + 1] & 0xFF;
                    op = sub;
                    size = sub == 0x84 ? 6 : 4;
                    break;
                }
                case 0x13: case 0x14: op = 0x12; size = 3; break; // ldc_w / ldc2_w -> ASM LDC
                case 0xC8: op = 0xA7; size = 5; break;          // goto_w -> goto
                case 0xC9: op = 0xA8; size = 5; break;          // jsr_w -> jsr (lifter refuses)
                case 0xAA: {                                    // tableswitch
                    int p = (pc + 4) & ~3;
                    int low = s4(code, p + 4), high = s4(code, p + 8);
                    if (high < low) return null;
                    size = p + 12 + (high - low + 1) * 4 - pc;
                    break;
                }
                case 0xAB: {                                    // lookupswitch
                    int p = (pc + 4) & ~3;
                    int pairs = s4(code, p + 4);
                    if (pairs < 0) return null;
                    size = p + 8 + pairs * 8 - pc;
                    break;
                }
                case 0x10: case 0x12: case 0xA9: case 0xBC:
                case 0x15: case 0x16: case 0x17: case 0x18: case 0x19:
                case 0x36: case 0x37: case 0x38: case 0x39: case 0x3A:
                    size = 2; break;
                case 0x11: case 0x84:
                case 0xB2: case 0xB3: case 0xB4: case 0xB5: case 0xB6: case 0xB7: case 0xB8:
                case 0xBB: case 0xBD: case 0xC0: case 0xC1: case 0xC6: case 0xC7:
                    size = 3; break;
                case 0xB9: case 0xBA: size = 5; break;          // invokeinterface/invokedynamic
                case 0xC5: size = 4; break;                     // multianewarray
                default:
                    size = (raw >= 0x99 && raw <= 0xA8) ? 3 : 1;   // branches, goto, jsr
            }
            while (n < nodes.length && nodes[n].getOpcode() == -1) n++;   // labels, line numbers
            if (n >= nodes.length || nodes[n].getOpcode() != op) return null;
            byPc[pc] = n;
            n++;
            pc += size;
        }
        while (n < nodes.length && nodes[n].getOpcode() == -1) n++;
        return n == nodes.length ? byPc : null;
    }

    public static final class Scope implements AutoCloseable {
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
            // Constructor resolution links/verifies this exact class without
            // enumerating unrelated signatures. ()V needs no optional types; the
            // constructor need not exist (interfaces also have none). Never invoke
            // the handle: neither a constructor nor <clinit> may execute here.
            try {
                java.lang.invoke.MethodHandles.privateLookupIn(cls, java.lang.invoke.MethodHandles.lookup())
                        .findConstructor(cls, java.lang.invoke.MethodType.methodType(void.class));
            } catch (NoSuchMethodException linkedWithoutNoArgConstructor) {
                // Resolution checked the class before discovering the absent member.
            } catch (IllegalAccessException e) {
                // MethodHandle resolution wraps verifier/linker failures. Preserve
                // the original failure so invalid input keeps INVALID_BYTECODE.
                if (e.getCause() instanceof LinkageError) throw (LinkageError)e.getCause();
                throw new IllegalStateException("Cannot link verifier class: " + owner, e);
            }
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
                if (isCallerSensitiveCall(call.owner, call.name, call.desc))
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
    public static boolean isCallerSensitiveCall(String owner, String name, String desc) {
        if ((owner.equals("java/lang/invoke/MethodHandles") && name.equals("lookup"))
                || (owner.equals("java/lang/Class") && (name.equals("forName") || name.equals("getClassLoader") || name.equals("newInstance")))
                || (owner.equals("java/lang/reflect/Method") && name.equals("invoke"))
                || (owner.equals("java/lang/reflect/Constructor") && name.equals("newInstance"))) {
            return true;
        }
        return callerSensitive(owner, name, desc);
    }
    private static boolean callerSensitive(String owner, String name, String desc) {
        if (!(owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("sun/") || owner.startsWith("jdk/"))) return false;
        try {
            Class<?> cls = Class.forName(owner.replace('/','.'), false, ClassLoader.getPlatformClassLoader());
            while (cls != null) {
                for (java.lang.reflect.Method method : cls.getDeclaredMethods()) {
                    if (!method.getName().equals(name) || !org.objectweb.asm.Type.getMethodDescriptor(method).equals(desc)) continue;
                    for (java.lang.annotation.Annotation annotation : method.getDeclaredAnnotations()) {
                        String ann = annotation.annotationType().getName();
                        if (ann.equals("jdk.internal.reflect.CallerSensitive") || ann.equals("sun.reflect.CallerSensitive")) return true;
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
