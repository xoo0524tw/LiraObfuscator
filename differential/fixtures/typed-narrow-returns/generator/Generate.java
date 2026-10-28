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
                method.visitVarInsn(ISTORE, 300);
                method.visitIincInsn(300, -12345);
                method.visitVarInsn(ILOAD, 300);
                method.visitInsn(IRETURN);
                method.visitMaxs(0, 0);
                method.visitEnd();
                return null;
            }
        }, 0);
        Files.write(file, writer.toByteArray());
    }
}
