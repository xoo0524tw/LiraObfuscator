import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/** Emits valid Java 8 bytecode exercising Lifter edge cases (dup+fold, swap cycles, branch/switch joins, raw boolean). */
public final class Generate implements Opcodes {
    private static final String OWNER = "diff/LifterEdgeSemantics";

    public static void main(String[] args) throws Exception {
        Path path = Paths.get(args[0], "diff", "LifterEdgeSemantics.class");
        ClassNode cls = new ClassNode();
        new ClassReader(Files.readAllBytes(path)).accept(cls, 0);
        for (MethodNode m : cls.methods) {
            if (m.name.equals("dupFold")) {
                reset(m);
                // iconst_5; dup; iload_0; iadd; imul; ireturn -> (5 + x) * 5
                m.visitInsn(ICONST_5);
                m.visitInsn(DUP);
                m.visitVarInsn(ILOAD, 0);
                m.visitInsn(IADD);
                m.visitInsn(IMUL);
                m.visitInsn(IRETURN);
            } else if (m.name.equals("swapBranch")) {
                reset(m);
                // Push (a + 1), (b + 2) into temp regs T(0), T(1), swap -> stack [T(1), T(0)].
                // Then test cond == 0:
                //   taken (join moves must swap T(1)<->T(0) cleanly into [T(0)=b+2, T(1)=a+1]):
                //     top * 100 + bottom = (a+1)*100 + (b+2)
                //   fallthrough (must keep [T(1), T(0)] intact!):
                //     top * 10 + bottom = (a+1)*10 + (b+2)
                Label taken = new Label();
                m.visitVarInsn(ILOAD, 0);
                m.visitInsn(ICONST_1);
                m.visitInsn(IADD);
                m.visitVarInsn(ILOAD, 1);
                m.visitInsn(ICONST_2);
                m.visitInsn(IADD);
                m.visitInsn(SWAP);
                m.visitVarInsn(ILOAD, 2);
                m.visitJumpInsn(IFEQ, taken);
                // Fallthrough: stack is [b+2, a+1] (top = a+1)
                m.visitIntInsn(BIPUSH, 10);
                m.visitInsn(IMUL);
                m.visitInsn(IADD);
                m.visitInsn(IRETURN);
                // Taken: stack is [b+2, a+1] (top = a+1)
                m.visitLabel(taken);
                m.visitIntInsn(BIPUSH, 100);
                m.visitInsn(IMUL);
                m.visitInsn(IADD);
                m.visitInsn(IRETURN);
            } else if (m.name.equals("swapSwitch")) {
                reset(m);
                // Push (k + 0), (b + 1), swap -> stack [T(1)=b+1, T(0)=k]
                // tableswitch pops T(0) as discriminant while T(1) must move into T(0) on join!
                Label l0 = new Label(), def = new Label();
                m.visitVarInsn(ILOAD, 2);
                m.visitInsn(ICONST_0);
                m.visitInsn(IADD);
                m.visitVarInsn(ILOAD, 1);
                m.visitInsn(ICONST_1);
                m.visitInsn(IADD);
                m.visitInsn(SWAP);
                m.visitTableSwitchInsn(0, 0, def, l0);
                m.visitLabel(l0);
                m.visitVarInsn(ILOAD, 0);
                m.visitInsn(IADD);
                m.visitInsn(IRETURN);
                m.visitLabel(def);
                m.visitIntInsn(BIPUSH, 100);
                m.visitInsn(IADD);
                m.visitInsn(IRETURN);
            } else if (m.name.equals("boolMask")) {
                reset(m);
                // Store raw int v directly into static & instance boolean fields and return raw int as boolean
                m.visitVarInsn(ILOAD, 1);
                m.visitFieldInsn(PUTSTATIC, OWNER, "staticFlag", "Z");
                m.visitVarInsn(ALOAD, 0);
                m.visitVarInsn(ILOAD, 1);
                m.visitFieldInsn(PUTFIELD, OWNER, "instanceFlag", "Z");
                m.visitVarInsn(ILOAD, 1);
                m.visitInsn(IRETURN);
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cls.accept(writer);
        Files.write(path, writer.toByteArray());
    }

    private static void reset(MethodNode m) {
        m.instructions.clear();
        m.tryCatchBlocks.clear();
        m.localVariables = null;
        m.visitCode();
    }
}
