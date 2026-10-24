package net.allenpixel.vmtool;

import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassWriter;
import net.allenpixel.nativetool.classfile.Cp;
import net.allenpixel.vmrt.Isa;
import net.allenpixel.vmrt.RuntimeAbi;

import java.util.List;
import java.util.Random;

/** Generates the CodePool class: implements Pool, materializes all encrypted streams and
 *  constant rows at class-init (straight-line helpers, no frames needed), then installs
 *  itself plus the opcode permutation into the runtime. */
public final class CodePoolGen {

    public static byte[] generate(String selfName, List<VmMethod> methods, Renamer ren,
                                  VmEncoder enc, Random rnd) {
        ClassFile cf = new ClassFile();
        cf.minor = 0;
        cf.major = 52;
        cf.access = ClassFile.ACC_PUBLIC | 0x0020;   // SUPER
        cf.thisClass = cf.addClassRef(cf.addUtf8(selfName));
        cf.superClass = cf.addClassRef(cf.addUtf8("java/lang/Object"));
        int poolCls = cf.addClassRef(cf.addUtf8(ren.name("net/allenpixel/vmrt/Pool")));
        cf.interfaces = new int[]{poolCls};

        String selfDesc = "L" + selfName + ";";
        addField(cf, "INSTANCE", selfDesc);
        addField(cf, "CODE", "[[I");
        addField(cf, "CONSTS", "[[Ljava/lang/Object;");
        addField(cf, "HANDLERS", "[[I");
        addField(cf, "PCMAPS", "[[I");
        addField(cf, "KEYS", "[I");
        addField(cf, "EXCREG", "[I");
        addField(cf, "CHECKSUMS", "[I");
        addField(cf, "WCOUNTS", "[I");
        addField(cf, "RCOUNTS", "[I");
        addField(cf, "SITES", "[[I");
        addField(cf, "ADPTS", "[[Ljava/lang/String;");

        String vmName = ren.name("net/allenpixel/vmrt/VM");
        int unpack = cf.addMemberRef(Cp.METHODREF, cf.addClassRef(cf.addUtf8(ren.name("net/allenpixel/vmrt/Isa"))),
                cf.addUtf8("unpack"), cf.addUtf8("([Ljava/lang/String;II)[I"));

        int n = methods.size();

        // ---- helper methods that fill the tables, split to respect the 64KB method limit
        int perHelper = 0;
        List<Integer[]> batches = new java.util.ArrayList<>();
        int start = 0;
        int est = 0;
        for (int i = 0; i < n; i++) {
            VmMethod m = methods.get(i);
            int cost = m.program.length * 2 + m.consts.size() * 40 + m.pcMap.length * 2
                    + siteRow(m).length * 2 + 200;
            if (est + cost > 24000 && i > start) { batches.add(new Integer[]{start, i}); start = i; est = 0; }
            est += cost;
        }
        if (n > start) batches.add(new Integer[]{start, n});

        // ---- <clinit>
        Asm cl = new Asm(cf);
        cl.newObject(cf.thisClass);
        cl.op(Asm.DUP);
        cl.invokespecial(cf.addMemberRef(Cp.METHODREF, cf.thisClass,
                cf.addUtf8("<init>"), cf.addUtf8("()V")));
        cl.putstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass,
                cf.addUtf8("INSTANCE"), cf.addUtf8(selfDesc)));
        emitIntArray(cl, cf, "KEYS", keyArray(methods));
        emitIntArray(cl, cf, "EXCREG", excArray(methods));
        emitIntArray(cl, cf, "CHECKSUMS", checksumArray(methods, enc));
        emitIntArray(cl, cf, "WCOUNTS", countArray(methods, true));
        emitIntArray(cl, cf, "RCOUNTS", countArray(methods, false));
        emitOuterArrays(cl, cf, n);
        int k = 0;
        for (Integer[] b : batches) {
            cl.invokestatic(cf.addMemberRef(Cp.METHODREF, cf.thisClass,
                    cf.addUtf8("init" + k++), cf.addUtf8("()V")));
        }
        cl.op(Asm.VRETURN);
        addMethod(cf, "<clinit>", "()V", ClassFile.ACC_STATIC, cl, 12, 3);

        // ---- per-batch helpers
        k = 0;
        for (Integer[] b : batches) {
            Asm h = new Asm(cf);
            for (int i = b[0]; i < b[1]; i++) emitMethodData(h, cf, methods.get(i), i, enc, unpack, rnd);
            h.op(Asm.VRETURN);
            addMethod(cf, "init" + k, "()V", ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC, h, 8, 2);
            k++;
        }

        // ---- default constructor
        Asm ctor = new Asm(cf);
        ctor.op(0x2A);   // aload_0
        ctor.invokespecial(ctor.cpMethodRef("java/lang/Object", "<init>", "()V"));
        ctor.op(Asm.VRETURN);
        addMethod(cf, "<init>", "()V", ClassFile.ACC_PUBLIC, ctor, 1, 1);

        // ---- install$ bootstrap (triggers clinit; body is empty)
        Asm boot = new Asm(cf);
        boot.op(Asm.VRETURN);
        addMethod(cf, "install$", "()V", ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, boot, 1, 0);

        // ---- Pool implementation
        addPoolMethod(cf, "wCount", "(I)I", "WCOUNTS", "[I", 1);
        addPoolMethod(cf, "rCount", "(I)I", "RCOUNTS", "[I", 1);
        addPoolMethod(cf, "sites", "(I)[I", "SITES", "[[I", 0);
        addPoolMethod(cf, "adapters", "(I)[Ljava/lang/String;", "ADPTS", "[[Ljava/lang/String;", 0);
        addPoolMethod(cf, "code", "(I)[I", "CODE", "[[I", 0);
        addPoolMethod(cf, "consts", "(I)[Ljava/lang/Object;", "CONSTS", "[[Ljava/lang/Object;", 0);
        addPoolMethod(cf, "handlers", "(I)[I", "HANDLERS", "[[I", 0);
        addPoolMethod(cf, "pcMap", "(I)[I", "PCMAPS", "[[I", 0);
        addPoolMethod(cf, "excReg", "(I)I", "EXCREG", "[I", 1);
        addPoolMethod(cf, "key", "(I)I", "KEYS", "[I", 1);
        addPoolMethod(cf, "checksum", "(I)I", "CHECKSUMS", "[I", 1);
        Asm opcodeKey = new Asm(cf);
        opcodeKey.pushInt(enc.xorKey()); opcodeKey.op(Asm.IRETURN);
        addMethod(cf, "opcodeKey", "()I", ClassFile.ACC_PUBLIC, opcodeKey, 1, 1);
        Asm abi = new Asm(cf);
        abi.pushInt(RuntimeAbi.MAJOR); abi.op(Asm.IRETURN);
        addMethod(cf, "abi", "()I", ClassFile.ACC_PUBLIC, abi, 1, 1);
        Asm features = new Asm(cf);
        features.pushInt(featureMask(methods)); features.op(Asm.IRETURN);
        addMethod(cf, "features", "()I", ClassFile.ACC_PUBLIC, features, 1, 1);
        Asm generator = new Asm(cf);
        generator.pushString(RuntimeAbi.GENERATOR); generator.op(Asm.ARETURN);
        addMethod(cf, "generator", "()Ljava/lang/String;", ClassFile.ACC_PUBLIC, generator, 1, 1);

        return ClassWriter.write(cf);
    }

    private static int[] keyArray(List<VmMethod> methods) {
        int[] a = new int[methods.size()];
        for (int i = 0; i < a.length; i++) a[i] = methods.get(i).key;
        return a;
    }

    /** FEATURE_SITES always; FEATURE_TYPED_INVOKE only when at least one site takes the
     *  typed route, so a pool that needs the adapter table advertises it and a runtime
     *  without typed support rejects the pair before any user code runs. Package scope so
     *  VmRewriter records the same mask in the conversion report. */
    static int featureMask(List<VmMethod> methods) {
        for (VmMethod m : methods)
            for (BridgePlan p : m.sites)
                if (p.typed()) return RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        return RuntimeAbi.FEATURE_SITES;
    }

    private static int[] excArray(List<VmMethod> methods) {
        int[] a = new int[methods.size()];
        for (int i = 0; i < a.length; i++) a[i] = methods.get(i).excReg;
        return a;
    }

    private static int[] checksumArray(List<VmMethod> methods, VmEncoder enc) {
        int[] a = new int[methods.size()];
        for (int i = 0; i < a.length; i++) a[i] = Isa.streamSum(enc.permute(methods.get(i).program, methods.get(i).opcodeWords));
        return a;
    }

    private static int[] countArray(List<VmMethod> methods, boolean words) {
        int[] a = new int[methods.size()];
        for (int i = 0; i < a.length; i++) a[i] = words ? methods.get(i).wCount : methods.get(i).rCount;
        return a;
    }

    /** Site table layout (RuntimeAbi.SITE_LAYOUT 1): a count header, one fixed row per
     *  site, then the packed register inputs. ProgramState validates every bound and the
     *  contiguity of the input region before execution. */
    static int[] siteRow(VmMethod m) {
        List<BridgePlan> sites = m.sites;
        int inputWords = 0;
        for (BridgePlan p : sites) inputWords += p.inputPacked.length;
        int[] out = new int[1 + sites.size() * 8 + inputWords];
        out[0] = sites.size();
        int row = 1;
        int input = 1 + sites.size() * 8;
        for (BridgePlan p : sites) {
            out[row++] = p.siteId;
            out[row++] = p.opVpc;
            out[row++] = p.vmOpcode;
            out[row++] = p.constIndex;
            out[row++] = p.dstReg;
            out[row++] = p.dstKind;
            out[row++] = input;
            out[row++] = p.inputPacked.length;
            for (int packed : p.inputPacked) out[input++] = packed;
        }
        return out;
    }

    /** static int[] FIELD = new int[]{...}; */
    private static void emitIntArray(Asm a, ClassFile cf, String field, int[] values) {
        a.pushInt(values.length);
        a.op(0xBC); a.op(10);                          // newarray int
        for (int i = 0; i < values.length; i++) {
            a.op(Asm.DUP);
            a.pushInt(i);
            a.pushInt(values[i]);
            a.op(Asm.IASTORE);
        }
        a.putstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field), cf.addUtf8("[I")));
    }

    private static void emitStringArray(Asm a, ClassFile cf, String[] chunks) {
        a.pushInt(chunks.length);
        a.anewarray(a.cpClass("java/lang/String"));
        for (int i = 0; i < chunks.length; i++) {
            a.op(Asm.DUP);
            a.pushInt(i);
            a.pushString(chunks[i]);
            a.op(Asm.AASTORE);
        }
    }

    /** static Object[][] CONSTS = new Object[n][]; etc. */
    private static void emitOuterArrays(Asm a, ClassFile cf, int n) {
        outer(a, cf, "CODE", "[[I", "[I", n);
        outer(a, cf, "CONSTS", "[[Ljava/lang/Object;", "[Ljava/lang/Object;", n);
        outer(a, cf, "HANDLERS", "[[I", "[I", n);
        outer(a, cf, "PCMAPS", "[[I", "[I", n);
        outer(a, cf, "SITES", "[[I", "[I", n);
        outer(a, cf, "ADPTS", "[[Ljava/lang/String;", "[Ljava/lang/String;", n);
    }

    private static void outer(Asm a, ClassFile cf, String field, String fieldDesc, String rowDesc, int n) {
        a.pushInt(n);
        a.anewarray(a.cpClass(rowDesc));
        a.putstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field), cf.addUtf8(fieldDesc)));
    }

    private static void emitMethodData(Asm h, ClassFile cf, VmMethod m, int index, VmEncoder enc,
                                       int unpack, Random rnd) {
        // CODE[index] = VM.unpack(chunks, len, key)
        int[] encProgram = enc.encode(m.program, m.opcodeWords, m.key);
        storeStream(h, cf, index, "CODE", encProgram, m.key, unpack);
        // HANDLERS[index]
        storeStream(h, cf, index, "HANDLERS", VmEncoder.encryptIntArray(m.handlers, m.key + 1), m.key + 1, unpack);
        // PCMAPS[index]
        storeStream(h, cf, index, "PCMAPS", VmEncoder.encryptIntArray(m.pcMap, m.key + 2), m.key + 2, unpack);
        // SITES[index]
        storeStream(h, cf, index, "SITES", VmEncoder.encryptIntArray(siteRow(m), m.key + 3), m.key + 3, unpack);
        // ADPTS[index] — one (encrypted) adapter name per site row; empty for legacy sites.
        storeStringRow(h, cf, index, "ADPTS", adapterNames(m));
        // CONSTS[index] = new Object[n]{...}
        int rowLocal = 0;
        int cpRow = cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8("CONSTS"), cf.addUtf8("[[Ljava/lang/Object;"));
        h.pushInt(m.consts.size());
        h.anewarray(h.cpClass("java/lang/Object"));
        h.astore(rowLocal);
        for (int ci = 0; ci < m.consts.size(); ci++) {
            VmMethod.Const c = m.consts.get(ci);
            h.aload(rowLocal);
            h.pushInt(ci);
            emitConst(h, cf, c, m.key, ci, unpack, rnd);
            h.op(Asm.AASTORE);
        }
        h.getstatic(cpRow);
        h.pushInt(index);
        h.aload(rowLocal);
        h.op(Asm.AASTORE);
    }

    /** One name per site row, encrypted with the method key (+4) and the row index as salt —
     *  the exact pair ProgramState decrypts. Legacy sites ship an empty string so a tampered
     *  row fails the runtime's empty-name check instead of silently resolving nothing. */
    static String[] adapterNames(VmMethod m) {
        List<BridgePlan> sites = m.sites;
        String[] out = new String[sites.size()];
        for (int i = 0; i < out.length; i++) {
            BridgePlan p = sites.get(i);
            out[i] = p.adapterName == null ? "" : VmEncoder.encryptString(p.adapterName, m.key + 4, i);
        }
        return out;
    }

    private static void storeStringRow(Asm h, ClassFile cf, int index, String field, String[] values) {
        emitStringArray(h, cf, values);
        int local = 1;
        h.astore(local);
        h.getstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field),
                cf.addUtf8("[[Ljava/lang/String;")));
        h.pushInt(index);
        h.aload(local);
        h.op(Asm.AASTORE);
    }

    private static void storeStream(Asm h, ClassFile cf, int index, String field, int[] data, int key, int unpack) {
        String[] chunks = VmEncoder.pack(data);
        emitStringArray(h, cf, chunks);
        h.pushInt(data.length);
        h.pushInt(key);
        h.invokestatic(unpack);                        // -> int[]
        int local = 0;
        h.astore(local);
        h.getstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field), cf.addUtf8("[[I")));
        h.pushInt(index);
        h.aload(local);
        h.op(Asm.AASTORE);
    }

    private static void emitConst(Asm h, ClassFile cf, VmMethod.Const c, int key, int salt,
                                  int unpack, Random rnd) {
        switch (c.kind) {
            case VmMethod.C_STRING: {
                String cipher = VmEncoder.encryptString(c.s1, key, salt);
                if (VmEncoder.utf8Len(cipher) > 60000) throw new IllegalArgumentException("string constant too large");
                // ciphertext ships as char[]: the runtime distinguishes "encrypted" (char[])
                // from "already resolved" (String) by type, so repeated uses never
                // re-decrypt a plaintext
                h.pushString(cipher);
                h.invokevirtual(h.cpMethodRef("java/lang/String", "toCharArray", "()[C"));
                break;
            }
            case VmMethod.C_CLASS: case VmMethod.C_PRIMITIVE: {
                // R5: both ship as String[1]; the content distinguishes them.
                // C_CLASS is descriptor form (L...; or [...), never a bare
                // primitive; C_PRIMITIVE is a single primitive char for NEWARR.
                h.pushInt(1);
                h.anewarray(h.cpClass("java/lang/String"));
                h.op(Asm.DUP);
                h.pushInt(0);
                h.pushString(c.s1);
                h.op(Asm.AASTORE);
                break;
            }
            case VmMethod.C_METHOD: case VmMethod.C_FIELD: {
                h.pushInt(5);
                h.anewarray(h.cpClass("java/lang/Object"));
                h.op(Asm.DUP); h.pushInt(0); h.pushInt(c.i1); h.boxInt(); h.op(Asm.AASTORE);
                h.op(Asm.DUP); h.pushInt(1); h.pushString(c.s1); h.op(Asm.AASTORE);
                h.op(Asm.DUP); h.pushInt(2); h.pushString(c.s2); h.op(Asm.AASTORE);
                h.op(Asm.DUP); h.pushInt(3); h.pushString(c.s3); h.op(Asm.AASTORE);
                break;
            }
            case VmMethod.C_SWITCH: {
                int specKey = rnd.nextInt();
                String[] chunks = VmEncoder.pack(VmEncoder.encryptIntArray(c.spec, specKey));
                emitStringArray(h, cf, chunks);
                h.pushInt(c.spec.length);
                h.pushInt(specKey);
                h.invokestatic(unpack);
                break;
            }
            default: throw new IllegalStateException("bad const kind");
        }
    }

    private static void addField(ClassFile cf, String name, String desc) {
        ClassFile.Member f = new ClassFile.Member();
        f.access = ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC;
        f.nameIdx = cf.addUtf8(name);
        f.descIdx = cf.addUtf8(desc);
        cf.fields.add(f);
    }

    private static void addMethod(ClassFile cf, String name, String desc, int access, Asm body,
                                  int maxStack, int maxLocals) {
        ClassFile.Member m = new ClassFile.Member();
        m.access = access;
        m.nameIdx = cf.addUtf8(name);
        m.descIdx = cf.addUtf8(desc);
        ClassFile.CodeAttr code = new ClassFile.CodeAttr();
        code.maxStack = maxStack;
        code.maxLocals = maxLocals;
        code.code = body.toByteArray();
        m.code = code;
        m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
        cf.methods.add(m);
    }

    private static void addPoolMethod(ClassFile cf, String name, String desc, String field, String fieldDesc, int mode) {
        Asm a = new Asm(cf);
        a.getstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field), cf.addUtf8(fieldDesc)));
        a.iload(1);
        if (mode == 0) { a.op(0x32); a.op(Asm.ARETURN); }   // aaload; areturn
        else { a.op(Asm.IALOAD); a.op(Asm.IRETURN); }
        addMethod(cf, name, desc, ClassFile.ACC_PUBLIC, a, 3, 2);
    }
}
