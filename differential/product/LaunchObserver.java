import java.lang.instrument.*;
import java.nio.file.*;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;

/** Test-only observer: record entry/normal exit while executing every original instruction. */
public final class LaunchObserver {
    private static final Set<String> seen = Collections.synchronizedSet(new HashSet<String>());
    public static void signal(String event) {
        if (seen.add(event)) System.err.println("P0P1_OBSERVER " + System.nanoTime() + " " + event);
        ProductScenarios.signal(event);
    }
    public static void premain(String config, Instrumentation instrumentation) throws Exception {
        final Map<String,Map<String,String>> watches = new HashMap<String,Map<String,String>>();
        for (String line : Files.readAllLines(Paths.get(config))) {
            String[] parts = line.split("\\t");
            if (parts.length != 2) throw new IllegalArgumentException("Invalid observer configuration");
            String[] method = parts[0].split("#");
            Map<String,String> methods = watches.get(method[0]);
            if (methods == null) { methods = new HashMap<String,String>(); watches.put(method[0],methods); }
            methods.put(method[1]+method[2],parts[1]);
        }
        signal("AGENT_READY");
        instrumentation.addTransformer(new ClassFileTransformer() {
            public byte[] transform(ClassLoader loader, String name, Class<?> redefining, ProtectionDomain domain, byte[] bytes) {
                final Map<String,String> methods = watches.get(name);
                if (methods == null) return null;
                ClassReader reader = new ClassReader(bytes);
                ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                reader.accept(new ClassVisitor(Opcodes.ASM9,writer) {
                    public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions) {
                        MethodVisitor visitor = super.visitMethod(access,name,descriptor,signature,exceptions);
                        final String label = methods.get(name+descriptor);
                        if (label == null || (access & (Opcodes.ACC_NATIVE|Opcodes.ACC_ABSTRACT)) != 0) return visitor;
                        return new MethodVisitor(Opcodes.ASM9,visitor) {
                            private void emit(String event) {
                                super.visitLdcInsn(event);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC,"LaunchObserver","signal","(Ljava/lang/String;)V",false);
                            }
                            public void visitCode() { super.visitCode(); emit("ENTER "+label); }
                            public void visitInsn(int opcode) {
                                if (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) emit("EXIT "+label);
                                super.visitInsn(opcode);
                            }
                        };
                    }
                },0);
                return writer.toByteArray();
            }
        });
    }
}
