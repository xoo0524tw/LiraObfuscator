package net.allenpixel.nativetool.rewrite;

import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassReader;
import net.allenpixel.nativetool.classfile.ClassWriter;
import net.allenpixel.nativetool.contract.ConversionReport;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import java.util.*;

/** JVM-owned resolution/initialization operations, executed in their original caller class.
 * The protected control flow stays in Native; each helper contains one original operation. */
final class NativeSemantics implements Opcodes {
    private NativeSemantics() {}

    static List<Map<String,Object>> lower(ClassFile cf, Set<String> selected) {
        byte[] input = ClassWriter.write(cf);
        org.objectweb.asm.ClassReader reader = new org.objectweb.asm.ClassReader(input);
        ClassNode owner = new ClassNode(); reader.accept(owner, 0);
        Set<String> names = new HashSet<>();
        for (MethodNode m : owner.methods) names.add(m.name);
        List<MethodNode> helpers = new ArrayList<>();
        List<Map<String,Object>> records = new ArrayList<>();
        int counter = 0;
        for (MethodNode method : owner.methods) {
            String identity = owner.name + "#" + method.name + "#" + method.desc;
            if (!selected.contains(identity)) continue;
            int position = 0;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                int index = position++;
                int op = instruction.getOpcode();
                String desc = null;
                if (op == GETSTATIC) desc = "()" + ((FieldInsnNode)instruction).desc;
                else if (op == PUTSTATIC) desc = "(" + ((FieldInsnNode)instruction).desc + ")V";
                else if (op == INVOKESTATIC) desc = ((MethodInsnNode)instruction).desc;
                else if (op == GETFIELD) desc = "(" + classDesc(((FieldInsnNode)instruction).owner) + ")" + ((FieldInsnNode)instruction).desc;
                else if (op == PUTFIELD) desc = "(" + classDesc(((FieldInsnNode)instruction).owner) + ((FieldInsnNode)instruction).desc + ")V";
                else if (op == INVOKEVIRTUAL || op == INVOKEINTERFACE ||
                        (op == INVOKESPECIAL && !((MethodInsnNode)instruction).name.equals("<init>"))) {
                    MethodInsnNode call = (MethodInsnNode)instruction;
                    desc = "(" + classDesc(op == INVOKESPECIAL ? owner.name : call.owner) + call.desc.substring(1);
                }
                else if (instruction instanceof LdcInsnNode && ((LdcInsnNode)instruction).cst instanceof Type)
                    desc = "()Ljava/lang/Class;";
                else if (op == CHECKCAST) desc = "(Ljava/lang/Object;)" + classDesc(((TypeInsnNode)instruction).desc);
                else if (op == INSTANCEOF) desc = "(Ljava/lang/Object;)I";
                else if (op == ANEWARRAY) desc = "(I)[" + classDesc(((TypeInsnNode)instruction).desc);
                else if (op == MULTIANEWARRAY) {
                    MultiANewArrayInsnNode multi = (MultiANewArrayInsnNode)instruction;
                    desc = "(" + "I".repeat(multi.dims) + ")" + multi.desc;
                }
                if (desc == null) continue;
                String name;
                do { name = "__fnj_sem$" + counter++; } while (!names.add(name));
                MethodNode helper = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, name, desc, null, null);
                int slot = 0;
                for (Type parameter : Type.getArgumentTypes(desc)) {
                    helper.instructions.add(new VarInsnNode(parameter.getOpcode(ILOAD), slot));
                    slot += parameter.getSize();
                }
                helper.instructions.add(instruction.clone(new HashMap<LabelNode,LabelNode>()));
                helper.instructions.add(new InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)));
                helper.maxLocals = slot;
                helpers.add(helper);
                method.instructions.set(instruction, new MethodInsnNode(INVOKESTATIC, owner.name, name, desc, false));
                Map<String,Object> record = new LinkedHashMap<>();
                record.put("source", identity); record.put("instructionIndex", index); record.put("opcode", op);
                if (instruction instanceof FieldInsnNode) {
                    FieldInsnNode field = (FieldInsnNode)instruction;
                    record.put("symbolic", field.owner + "#" + field.name + "#" + field.desc);
                } else if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode)instruction;
                    record.put("symbolic", call.owner + "#" + call.name + "#" + call.desc);
                }
                record.put("bridge", owner.name + "#" + name + "#" + desc);
                record.put("execution", "java-original-caller-single-op");
                records.add(record);
            }
        }
        if (helpers.isEmpty()) return records;
        owner.methods.addAll(helpers);
        // Seed with the original pool: existing CP indices and opaque attributes keep their
        // identities. ASM recalculates offsets, exception tables, switches and frame labels.
        org.objectweb.asm.ClassWriter writer = new org.objectweb.asm.ClassWriter(reader, org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
        owner.accept(writer);
        ClassFile lowered = ClassReader.parse(writer.toByteArray());
        // Do not re-emit untouched Java stubs/pool initializers. Even equivalent ldc
        // encodings would invalidate their exact-byte artifact receipts.
        Map<String,ClassFile.Member> originals = new HashMap<>();
        for (ClassFile.Member m : cf.methods) originals.put(m.name(cf) + "#" + m.desc(cf), m);
        for (int i = 0; i < lowered.methods.size(); i++) {
            ClassFile.Member m = lowered.methods.get(i);
            String signature = m.name(lowered) + "#" + m.desc(lowered);
            if (!selected.contains(cf.className() + "#" + signature) && originals.containsKey(signature))
                lowered.methods.set(i, originals.get(signature));
        }
        for (Map<String,Object> row : records) {
            String[] id = ((String)row.get("bridge")).split("#", -1);
            row.put("codeSha256", ConversionReport.hash(lowered.findMethod(id[1], id[2]).code.code));
        }
        cf.cp.clear(); cf.cp.addAll(lowered.cp);
        cf.methods.clear(); cf.methods.addAll(lowered.methods);
        cf.thisClass = lowered.thisClass; cf.superClass = lowered.superClass; cf.interfaces = lowered.interfaces;
        return records;
    }

    private static String classDesc(String name) { return name.startsWith("[") ? name : "L" + name + ";"; }
}
