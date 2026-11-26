package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.vmrt.Isa;
import net.allenpixel.obfuscator.vmrt.RuntimeAbi;

import java.util.List;
import java.util.Random;

/** Generates the CodePool class: implements Pool, materializes all encrypted streams and
 *  constant rows at class-init (straight-line helpers, no frames needed), then installs
 *  itself plus the opcode permutation into the runtime. */
public final class CodePoolGen {

    public static byte[] generate(String selfName, List<VmMethod> methods, Renamer ren,
                                  VmEncoder enc, Random rnd) {
        return generate(selfName, methods, ren, enc, rnd, false, 0L);
    }

    public static byte[] generate(String selfName, List<VmMethod> methods, Renamer ren,
                                  VmEncoder enc, Random rnd, boolean coupleNativeEnvelope, long expectedEnvelope) {
        ClassFile cf = new ClassFile();
        cf.minor = 0;
        cf.major = 52;
        cf.access = ClassFile.ACC_PUBLIC | 0x0020;   // SUPER
        cf.thisClass = cf.addClassRef(cf.addUtf8(selfName));
        cf.superClass = cf.addClassRef(cf.addUtf8("java/lang/Object"));
        int poolCls = cf.addClassRef(cf.addUtf8(ren.name("net/allenpixel/obfuscator/vmrt/Pool")));
        cf.interfaces = new int[]{poolCls};

        // Per-build randomized internal field & helper names (removes static CodePool fingerprints).
        java.util.Set<String> usedNames = new java.util.HashSet<>();
        usedNames.add("INSTANCE");
        usedNames.add("install$");
        String fCode = uniqueIdent(rnd, usedNames);
        String fConsts = uniqueIdent(rnd, usedNames);
        String fHandlers = uniqueIdent(rnd, usedNames);
        String fPcmaps = uniqueIdent(rnd, usedNames);
        String fKeys = uniqueIdent(rnd, usedNames);
        String fExcreg = uniqueIdent(rnd, usedNames);
        String fChecksums = uniqueIdent(rnd, usedNames);
        String fWcounts = uniqueIdent(rnd, usedNames);
        String fRcounts = uniqueIdent(rnd, usedNames);
        String fSites = uniqueIdent(rnd, usedNames);
        String fAdpts = uniqueIdent(rnd, usedNames);
        String initPrefix = uniqueIdent(rnd, usedNames);

        String selfDesc = "L" + selfName + ";";
        addField(cf, "INSTANCE", selfDesc, true);
        addField(cf, fCode, "[[I", false);
        addField(cf, fConsts, "[[Ljava/lang/Object;", false);
        addField(cf, fHandlers, "[[I", false);
        addField(cf, fPcmaps, "[[I", false);
        addField(cf, fKeys, "[I", false);
        addField(cf, fExcreg, "[I", false);
        addField(cf, fChecksums, "[I", false);
        addField(cf, fWcounts, "[I", false);
        addField(cf, fRcounts, "[I", false);
        addField(cf, fSites, "[[I", false);
        addField(cf, fAdpts, "[[Ljava/lang/String;", false);

        int unpack = cf.addMemberRef(Cp.METHODREF, cf.addClassRef(cf.addUtf8(ren.name("net/allenpixel/obfuscator/vmrt/Isa"))),
                cf.addUtf8("unpack"), cf.addUtf8("([Ljava/lang/String;II)[I"));
        int envRef = coupleNativeEnvelope
                ? cf.addMemberRef(Cp.METHODREF, cf.addClassRef(cf.addUtf8("net/allenpixel/obfuscator/nativeloader/NativeLoader")),
                        cf.addUtf8("capabilityEnvelope"), cf.addUtf8("()J"))
                : -1;
        int envMix = coupleNativeEnvelope ? (int) (expectedEnvelope ^ (expectedEnvelope >>> 32)) : 0;

        int n = methods.size();

        // ---- helper methods that fill the tables, split to respect the 64KB method limit
        List<Integer[]> batches = new java.util.ArrayList<>();
        int start = 0;
        int est = 0;
        for (int i = 0; i < n; i++) {
            VmMethod m = methods.get(i);
            int cost = m.program.length * 2 + m.consts.size() * 40 + m.pcMap.length * 2
                    + siteRow(m).length * 2 + 240;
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
        emitIntArray(cl, cf, fKeys, keyArray(methods));
        emitIntArray(cl, cf, fExcreg, excArray(methods));
        emitIntArray(cl, cf, fChecksums, checksumArray(methods, enc));
        emitIntArray(cl, cf, fWcounts, countArray(methods, true));
        emitIntArray(cl, cf, fRcounts, countArray(methods, false));
        emitOuterArrays(cl, cf, n, fCode, fConsts, fHandlers, fPcmaps, fSites, fAdpts);
        int k = 0;
        for (Integer[] b : batches) {
            cl.invokestatic(cf.addMemberRef(Cp.METHODREF, cf.thisClass,
                    cf.addUtf8(initPrefix + k++), cf.addUtf8("()V")));
        }
        cl.op(Asm.VRETURN);
        addMethod(cf, "<clinit>", "()V", ClassFile.ACC_STATIC, cl, 12, 3);

        // ---- per-batch helpers
        k = 0;
        for (Integer[] b : batches) {
            Asm h = new Asm(cf);
            for (int i = b[0]; i < b[1]; i++) {
                emitMethodData(h, cf, methods.get(i), i, enc, unpack, envRef, envMix,
                        fCode, fConsts, fHandlers, fPcmaps, fSites, fAdpts, rnd);
            }
            h.op(Asm.VRETURN);
            addMethod(cf, initPrefix + k, "()V", ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC, h, 12, 2);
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
        addPoolMethod(cf, "wCount", "(I)I", fWcounts, "[I", 1);
        addPoolMethod(cf, "rCount", "(I)I", fRcounts, "[I", 1);
        addPoolMethod(cf, "sites", "(I)[I", fSites, "[[I", 0);
        addPoolMethod(cf, "adapters", "(I)[Ljava/lang/String;", fAdpts, "[[Ljava/lang/String;", 0);
        addPoolMethod(cf, "code", "(I)[I", fCode, "[[I", 0);
        addPoolMethod(cf, "consts", "(I)[Ljava/lang/Object;", fConsts, "[[Ljava/lang/Object;", 0);
        addPoolMethod(cf, "handlers", "(I)[I", fHandlers, "[[I", 0);
        addPoolMethod(cf, "pcMap", "(I)[I", fPcmaps, "[[I", 0);
        addPoolMethod(cf, "excReg", "(I)I", fExcreg, "[I", 1);
        addPoolMethod(cf, "key", "(I)I", fKeys, "[I", 1);
        addPoolMethod(cf, "checksum", "(I)I", fChecksums, "[I", 1);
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

    /** Advertise each typed family independently, including mixed invoke/field pools.
     *  VmRewriter records this same mask in the conversion report. */
    static int featureMask(List<VmMethod> methods) {
        int mask = RuntimeAbi.FEATURE_SITES;
        for (VmMethod m : methods)
            for (BridgePlan p : m.sites)
                if (p.typed()) mask |= p.field()
                        ? RuntimeAbi.FEATURE_TYPED_FIELD : RuntimeAbi.FEATURE_TYPED_INVOKE;
        return mask;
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
    private static void emitOuterArrays(Asm a, ClassFile cf, int n,
                                        String fCode, String fConsts, String fHandlers,
                                        String fPcmaps, String fSites, String fAdpts) {
        outer(a, cf, fCode, "[[I", "[I", n);
        outer(a, cf, fConsts, "[[Ljava/lang/Object;", "[Ljava/lang/Object;", n);
        outer(a, cf, fHandlers, "[[I", "[I", n);
        outer(a, cf, fPcmaps, "[[I", "[I", n);
        outer(a, cf, fSites, "[[I", "[I", n);
        outer(a, cf, fAdpts, "[[Ljava/lang/String;", "[Ljava/lang/String;", n);
    }

    private static void outer(Asm a, ClassFile cf, String field, String fieldDesc, String rowDesc, int n) {
        a.pushInt(n);
        a.anewarray(a.cpClass(rowDesc));
        a.putstatic(cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(field), cf.addUtf8(fieldDesc)));
    }

    private static void emitMethodData(Asm h, ClassFile cf, VmMethod m, int index, VmEncoder enc,
                                       int unpack, int envRef, int envMix,
                                       String fCode, String fConsts, String fHandlers,
                                       String fPcmaps, String fSites, String fAdpts, Random rnd) {
        // CODE[index] = Isa.unpack(chunks, len, key [^ envelopeMix])
        int[] encProgram = enc.encode(m.program, m.opcodeWords, m.key ^ envMix);
        storeStream(h, cf, index, fCode, encProgram, m.key, unpack, envRef);
        // HANDLERS[index]
        storeStream(h, cf, index, fHandlers, VmEncoder.encryptIntArray(m.handlers, (m.key + 1) ^ envMix), m.key + 1, unpack, envRef);
        // PCMAPS[index]
        storeStream(h, cf, index, fPcmaps, VmEncoder.encryptIntArray(m.pcMap, (m.key + 2) ^ envMix), m.key + 2, unpack, envRef);
        // SITES[index]
        storeStream(h, cf, index, fSites, VmEncoder.encryptIntArray(siteRow(m), (m.key + 3) ^ envMix), m.key + 3, unpack, envRef);
        // ADPTS[index] — one (encrypted) adapter name per site row; empty for legacy sites.
        storeStringRow(h, cf, index, fAdpts, adapterNames(m));
        // CONSTS[index] = new Object[n]{...}
        int rowLocal = 0;
        int cpRow = cf.addMemberRef(Cp.FIELDREF, cf.thisClass, cf.addUtf8(fConsts), cf.addUtf8("[[Ljava/lang/Object;"));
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

    private static void storeStream(Asm h, ClassFile cf, int index, String field, int[] data,
                                    int key, int unpack, int envRef) {
        String[] chunks = VmEncoder.pack(data);
        emitStringArray(h, cf, chunks);
        h.pushInt(data.length);
        h.pushInt(key);
        if (envRef >= 0) {
            // Fold live 64-bit native capability envelope into decryption key (silent poisoning on tamper).
            h.invokestatic(envRef);
            h.op(0x5C);          // dup2
            h.pushInt(32);
            h.op(0x7D);          // lushr
            h.op(0x83);          // lxor
            h.op(0x88);          // l2i
            h.op(0x82);          // ixor
        }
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

    private static void addField(ClassFile cf, String name, String desc, boolean isPublic) {
        ClassFile.Member f = new ClassFile.Member();
        f.access = (isPublic ? ClassFile.ACC_PUBLIC : ClassFile.ACC_PRIVATE) | ClassFile.ACC_STATIC;
        f.nameIdx = cf.addUtf8(name);
        f.descIdx = cf.addUtf8(desc);
        cf.fields.add(f);
    }

    private static String uniqueIdent(Random rnd, java.util.Set<String> used) {
        for (;;) {
            int len = 3 + rnd.nextInt(5);
            StringBuilder sb = new StringBuilder(len);
            for (int i = 0; i < len; i++) {
                int c = rnd.nextInt(i == 0 ? 26 : 52);
                sb.append(c < 26 ? (char) ('a' + c) : (char) ('A' + c - 26));
            }
            String s = sb.toString();
            if (used.add(s)) return s;
        }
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
