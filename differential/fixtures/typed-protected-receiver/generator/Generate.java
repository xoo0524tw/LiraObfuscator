import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class Generate {
    public static void main(String[] args) throws Exception {
        Path path = Paths.get(args[0]).resolve("sub/Sub.class");
        ClassReader reader = new ClassReader(Files.readAllBytes(path));
        ClassWriter writer = new ClassWriter(reader, 0);
        final int[] changed = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                       String signature, String[] exceptions) {
                MethodVisitor delegate = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("call") && !name.equals("get") && !name.equals("put")) return delegate;
                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override public void visitMethodInsn(int opcode, String owner, String name,
                                                          String descriptor, boolean itf) {
                        if (opcode == Opcodes.INVOKEVIRTUAL && name.equals("value")) {
                            owner = "base/Base";
                            changed[0]++;
                        }
                        super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                    }
                    @Override public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        if (name.equals("number")) {
                            owner = "base/Base";
                            changed[0]++;
                        }
                        super.visitFieldInsn(opcode, owner, name, descriptor);
                    }
                };
            }
        }, 0);
        if (changed[0] != 3) throw new AssertionError("expected three protected sites, got " + changed[0]);
        Files.write(path, writer.toByteArray());
    }
}
