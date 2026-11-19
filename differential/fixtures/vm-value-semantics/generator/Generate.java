import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/** Generate valid bytecode for operand shapes that javac does not emit. */
public final class Generate implements Opcodes {
    private static final String BOX = "diff/VmValueSemantics$Box";

    public static void main(String[] args) throws Exception {
        Path path = Paths.get(args[0], "diff", "VmValueSemantics.class");
        ClassNode cls = new ClassNode();
        new ClassReader(Files.readAllBytes(path)).accept(cls, 0);
        for (MethodNode method : cls.methods) {
            if (method.name.equals("alias")) {
                resetCode(method);
                method.visitTypeInsn(NEW, BOX);
                method.visitInsn(DUP);
                method.visitVarInsn(ASTORE, 0);
                method.visitLdcInsn(42L);
                method.visitInsn(DCONST_0);
                method.visitMethodInsn(INVOKESPECIAL, BOX, "<init>", "(JD)V", false);
                method.visitVarInsn(ALOAD, 0);
                method.visitFieldInsn(GETFIELD, BOX, "value", "J");
                method.visitInsn(LRETURN);
            } else if (method.name.equals("booleanStore")) {
                resetCode(method);
                method.visitInsn(ICONST_1);
                method.visitIntInsn(NEWARRAY, T_BOOLEAN);
                method.visitInsn(DUP);
                method.visitInsn(ICONST_0);
                method.visitVarInsn(ILOAD, 0);
                method.visitInsn(BASTORE);
                method.visitInsn(ICONST_0);
                method.visitInsn(BALOAD);
                method.visitInsn(IRETURN);
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cls.accept(writer);
        Files.write(path, writer.toByteArray());
    }

    private static void resetCode(MethodNode method) {
        method.instructions.clear();
        method.localVariables = null;
        method.visitCode();
    }
}
