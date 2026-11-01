package net.allenpixel.obfuscator.nativetool.rewrite;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.contract.ConversionReport;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import java.util.*;

/** JVM-owned resolution/initialization operations, executed in their original caller class.
 * The protected control flow stays in Native; each helper contains one original operation. */
final class NativeSemantics implements Opcodes {
    private NativeSemantics() {}

    static List<Map<String,Object>> lower(ClassFile cf, Set<String> selected) throws AnalyzerException {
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
            Frame<BasicValue>[] frames=BytecodeGuard.referenceFrames(owner,method);
            int position = 0;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                int index = position++;
                int op = instruction.getOpcode();
                String desc = null;
                boolean constructor=op==INVOKESPECIAL && ((MethodInsnNode)instruction).name.equals("<init>");
                boolean prefix=op==NEW || constructor;
                boolean nullReceiver=false;
                String receiver=null;
                if(op==GETFIELD || op==PUTFIELD || op==INVOKEVIRTUAL || op==INVOKEINTERFACE ||
                        (op==INVOKESPECIAL && !((MethodInsnNode)instruction).name.equals("<init>"))) {
                    // Unreachable instructions remain in the interpreter stream; emitting a
                    // Java helper would otherwise invent verifier obligations for dead code.
                    Frame<BasicValue> frame=frames[index];if(frame==null)continue;
                    int arguments=instruction instanceof MethodInsnNode ? Type.getArgumentTypes(((MethodInsnNode)instruction).desc).length : op==PUTFIELD ? 1 : 0;
                    Type actual=frame.getStack(frame.getStackSize()-arguments-1).getType();
                    nullReceiver=BasicInterpreter.NULL_TYPE.equals(actual);
                    receiver=nullReceiver ? "Ljava/lang/Object;" : actual.getDescriptor();
                }
                if(op==NEW)desc="()Ljava/lang/Class;";
                else if(constructor)desc="()V";
                else if (op == GETSTATIC) desc = "()" + ((FieldInsnNode)instruction).desc;
                else if (op == PUTSTATIC) desc = "(" + ((FieldInsnNode)instruction).desc + ")V";
                else if (op == INVOKESTATIC) desc = ((MethodInsnNode)instruction).desc;
                else if (op == GETFIELD) desc = "(" + receiver + ")" + ((FieldInsnNode)instruction).desc;
                else if (op == PUTFIELD) desc = "(" + receiver + ((FieldInsnNode)instruction).desc + ")V";
                else if (op == INVOKEVIRTUAL || op == INVOKEINTERFACE ||
                        (op == INVOKESPECIAL && !((MethodInsnNode)instruction).name.equals("<init>"))) {
                    MethodInsnNode call = (MethodInsnNode)instruction;
                    desc = "(" + receiver + call.desc.substring(1);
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
                    helper.instructions.add(slot==0 && nullReceiver ? new InsnNode(ACONST_NULL) : new VarInsnNode(parameter.getOpcode(ILOAD), slot));
                    slot += parameter.getSize();
                }
                if(op==NEW)helper.instructions.add(new LdcInsnNode(Type.getObjectType(((TypeInsnNode)instruction).desc)));
                else if(constructor) {
                    MethodInsnNode call=(MethodInsnNode)instruction;
                    helper.instructions.add(new MethodInsnNode(INVOKESTATIC,"java/lang/invoke/MethodHandles","lookup","()Ljava/lang/invoke/MethodHandles$Lookup;",false));
                    helper.instructions.add(new LdcInsnNode(Type.getObjectType(call.owner)));
                    helper.instructions.add(new LdcInsnNode(call.desc));
                    helper.instructions.add(new MethodInsnNode(INVOKESTATIC,"net/allenpixel/obfuscator/nativeloader/NativeLoader","checkConstructor",
                        "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/Class;Ljava/lang/String;)V",false));
                } else helper.instructions.add(instruction.clone(new HashMap<LabelNode,LabelNode>()));
                helper.instructions.add(new InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)));
                helper.maxLocals = slot;
                helpers.add(helper);
                MethodInsnNode bridgeCall=new MethodInsnNode(INVOKESTATIC, owner.name, name, desc, false);
                if(prefix) {
                    InsnList checks=new InsnList();checks.add(bridgeCall);if(op==NEW)checks.add(new InsnNode(POP));
                    method.instructions.insertBefore(instruction,checks);
                } else method.instructions.set(instruction,bridgeCall);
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
                record.put("execution", prefix ? "java-original-caller-resolution-check" : "java-original-caller-single-op");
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
