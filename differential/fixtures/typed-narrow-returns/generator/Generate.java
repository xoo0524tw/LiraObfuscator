import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.objectweb.asm.*;

/** Exercise an actual WIDE IINC with a signed immediate, not javac's narrow local. */
public final class Generate implements Opcodes {
    public static void main(String[] args) throws Exception {
        Path file = Paths.get(args[0], "diff", "TypedNarrowReturns.class");
        ClassReader reader = new ClassReader(Files.readAllBytes(file));
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                       String signature, String[] exceptions) {
                if (!name.equals("wide") || !desc.equals("(I)I"))
                    return super.visitMethod(access, name, desc, signature, exceptions);
                MethodVisitor method = super.visitMethod(access, name, desc, signature, exceptions);
                method.visitCode();
                method.visitVarInsn(ILOAD, 0);
                // Keep maxLocals inside the VM's existing 256-local capability.
                // The large signed increment itself forces the WIDE encoding.
                method.visitVarInsn(ISTORE, 200);
                method.visitIincInsn(200, -12345);
                method.visitVarInsn(ILOAD, 200);
                method.visitInsn(IRETURN);
                method.visitMaxs(0, 0);
                method.visitEnd();
                return null;
            }
        }, 0);
        Files.write(file, writer.toByteArray());
    }
}
