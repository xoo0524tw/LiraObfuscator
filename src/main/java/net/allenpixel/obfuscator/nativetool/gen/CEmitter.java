package net.allenpixel.obfuscator.nativetool.gen;

import net.allenpixel.obfuscator.nativetool.pack.BlobPacker;
import net.allenpixel.obfuscator.nativetool.serialize.Conversion;
import net.allenpixel.obfuscator.nativetool.serialize.Descriptor;
import net.allenpixel.obfuscator.nativetool.serialize.Serializer;

import java.util.List;

/** Emits the generated C translation unit (jnic_data.c): AEAD-encrypted bytecode and string blobs,
 *  ref pools, method defs, remap arrays, JNI stubs, per-class RegisterNatives tables,
 *  JNI_OnLoad and the registerNatives1 export. Zero plaintext class/method/string literals in .rdata. */
public final class CEmitter {
    public static final String LOADER_CLASS = "net/allenpixel/obfuscator/nativeloader/NativeLoader";

    public static final class ClassRec {
        public int nameStr;
        public int remapBase;
        public final List<Integer[]> natives = new java.util.ArrayList<>(); // {nameStr, descStr, defIdx}
    }

    private final Conversion conv;
    private final List<ClassRec> classRecs;
    private final BlobPacker.SealedBlob codeBlob;
    private final byte[] codeKeyMasked;
    private final int codeKeyMask;
    private final byte[] codeNonce;
    private final BlobPacker.SealedBlob strBlob;
    private final byte[] strKeyMasked;
    private final int strKeyMask;
    private final byte[] strNonce;
    private final java.util.Map<Integer, String> directFunctions;
    private final int nvmCount;
    private final BlobPacker.SealedBlob nvmBlob;
    private final byte[] nvmKeyMasked;
    private final int nvmKeyMask;
    private final byte[] nvmNonce;

    /** Bit-identical expected clean integrity token shared with jnic_interp.c fnj_init(). */
    public static long expectedIntegrityToken(int codeKeyMask, int strKeyMask, int nvmKeyMask) {
        long c = Integer.toUnsignedLong(codeKeyMask);
        long s = Integer.toUnsignedLong(strKeyMask);
        long v = Integer.toUnsignedLong(nvmKeyMask);
        return (c << 32) ^ s ^ ((v << 16) | (v >>> 16)) ^ 0x4C49524153344F4BL;
    }

    /** Deterministically derives {@code {codeKeyMask, strKeyMask, nvmKeyMask}} from a shared 64-bit envelope seed. */
    public static int[] deriveEnvelopeMasks(long envelopeSeed) {
        long z1 = splitMix64(envelopeSeed ^ 0x9E3779B97F4A7C15L);
        long z2 = splitMix64(z1 ^ 0xBF58476D1CE4E5B9L);
        long z3 = splitMix64(z2 ^ 0x94D049BB133111EBL);
        return new int[] {
                (int) (z1 ^ (z1 >>> 32)),
                (int) (z2 ^ (z2 >>> 32)),
                (int) (z3 ^ (z3 >>> 32))
        };
    }

    /** Computes the exact expected 64-bit clean capability envelope token for a shared envelope seed. */
    public static long expectedIntegrityTokenForSeed(long envelopeSeed) {
        int[] masks = deriveEnvelopeMasks(envelopeSeed);
        return expectedIntegrityToken(masks[0], masks[1], masks[2]);
    }

    private static long splitMix64(long x) {
        long z = x + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public CEmitter(Conversion conv, List<ClassRec> classRecs,
                    BlobPacker.SealedBlob codeBlob, byte[] codeKeyMasked, int codeKeyMask, byte[] codeNonce,
                    BlobPacker.SealedBlob strBlob, byte[] strKeyMasked, int strKeyMask, byte[] strNonce) {
        this(conv, classRecs, codeBlob, codeKeyMasked, codeKeyMask, codeNonce,
                strBlob, strKeyMasked, strKeyMask, strNonce, java.util.Collections.emptyMap(),
                0, null, null, 0, null);
    }

    public CEmitter(Conversion conv, List<ClassRec> classRecs,
                    BlobPacker.SealedBlob codeBlob, byte[] codeKeyMasked, int codeKeyMask, byte[] codeNonce,
                    BlobPacker.SealedBlob strBlob, byte[] strKeyMasked, int strKeyMask, byte[] strNonce,
                    java.util.Map<Integer, String> directFunctions) {
        this(conv, classRecs, codeBlob, codeKeyMasked, codeKeyMask, codeNonce,
                strBlob, strKeyMasked, strKeyMask, strNonce, directFunctions,
                0, null, null, 0, null);
    }

    public CEmitter(Conversion conv, List<ClassRec> classRecs,
                    BlobPacker.SealedBlob codeBlob, byte[] codeKeyMasked, int codeKeyMask, byte[] codeNonce,
                    BlobPacker.SealedBlob strBlob, byte[] strKeyMasked, int strKeyMask, byte[] strNonce,
                    java.util.Map<Integer, String> directFunctions,
                    int nvmCount, BlobPacker.SealedBlob nvmBlob, byte[] nvmKeyMasked, int nvmKeyMask, byte[] nvmNonce) {
        this.conv = conv;
        this.classRecs = classRecs;
        this.codeBlob = codeBlob;
        this.codeKeyMasked = codeKeyMasked;
        this.codeKeyMask = codeKeyMask;
        this.codeNonce = codeNonce;
        this.strBlob = strBlob;
        this.strKeyMasked = strKeyMasked;
        this.strKeyMask = strKeyMask;
        this.strNonce = strNonce;
        this.directFunctions = directFunctions == null ? java.util.Collections.emptyMap() : directFunctions;
        this.nvmCount = nvmCount;
        this.nvmBlob = nvmBlob;
        this.nvmKeyMasked = nvmKeyMasked != null ? nvmKeyMasked : new byte[32];
        this.nvmKeyMask = nvmKeyMask;
        this.nvmNonce = nvmNonce != null ? nvmNonce : new byte[12];
    }

    public String emit() {
        StringBuilder b = new StringBuilder(1 << 20);
        b.append("/* Generated by lira-native. Do not edit. */\n");
        b.append("#include \"jnic_interp.h\"\n#include <string.h>\n#include <math.h>\n\n");

        // ---- encrypted string table metadata (no plaintext strings in .rdata) ----
        b.append("const jint fnj_str_count = ").append(conv.str.strings.size()).append(";\n");
        b.append("const unsigned char fnj_str_blob[] = {\n");
        emitBytes(b, strBlob.ciphertext);
        b.append("};\nconst jint fnj_str_blob_len = ").append(strBlob.ciphertext.length).append(";\n");
        b.append("const unsigned char fnj_str_key[32] = {\n");
        emitBytes(b, strKeyMasked);
        b.append("};\nconst uint32_t fnj_str_key_mask = ").append(Integer.toUnsignedString(strKeyMask)).append("u;\n");
        b.append("const unsigned char fnj_str_nonce[12] = {\n");
        emitBytes(b, strNonce);
        b.append("};\nconst unsigned char fnj_str_tag[16] = {\n");
        emitBytes(b, strBlob.tag);
        b.append("};\n\n");

        // ---- method refs ----
        b.append("const fnj_mref fnj_mrefs[] = {\n");
        if (conv.methods.isEmpty()) b.append("{0}\n");
        else for (Serializer.MethodRef m : conv.methods)
            b.append('{').append(m.clsStr).append(',').append(m.nameStr).append(',').append(m.descStr)
             .append(',').append(m.kind).append(',').append(m.itf).append("},\n");
        b.append("};\nconst jint fnj_mref_count = ").append(conv.methods.size()).append(";\n\n");

        b.append("const fnj_fref fnj_frefs[] = {\n");
        if (conv.fields.isEmpty()) b.append("{0}\n");
        else for (Serializer.FieldRef f : conv.fields)
            b.append('{').append(f.clsStr).append(',').append(f.nameStr).append(',').append(f.descStr)
             .append(',').append(f.kind).append("},\n");
        b.append("};\nconst jint fnj_fref_count = ").append(conv.fields.size()).append(";\n\n");

        b.append("const jint fnj_ints[] = {");
        if (conv.ints.isEmpty()) b.append('0');
        else for (int i = 0; i < conv.ints.size(); i++) {
            if (i > 0) b.append(',');
            int iv = conv.ints.get(i);
            b.append(iv == Integer.MIN_VALUE ? "(-2147483647 - 1)" : Integer.toString(iv));
        }
        b.append("};\nconst jint fnj_int_count = ").append(conv.ints.size()).append(";\n");

        b.append("const jlong fnj_longs[] = {");
        if (conv.longs.isEmpty()) b.append("0LL");
        else for (int i = 0; i < conv.longs.size(); i++) {
            if (i > 0) b.append(',');
            long lv = conv.longs.get(i);
            b.append(lv == Long.MIN_VALUE ? "(-9223372036854775807LL - 1)" : (lv + "LL"));
        }
        b.append("};\nconst jint fnj_long_count = ").append(conv.longs.size()).append(";\n");

        b.append("const jfloat fnj_floats[] = {");
        if (conv.floats.isEmpty()) b.append("0.0f");
        else for (int i = 0; i < conv.floats.size(); i++) {
            if (i > 0) b.append(',');
            float fv = Float.intBitsToFloat(conv.floats.get(i));
            b.append("(jfloat)").append(floatLiteral(fv));
        }
        b.append("};\nconst jint fnj_float_count = ").append(conv.floats.size()).append(";\n");

        b.append("const jdouble fnj_doubles[] = {");
        if (conv.doubles.isEmpty()) b.append("0.0");
        else for (int i = 0; i < conv.doubles.size(); i++) {
            if (i > 0) b.append(',');
            double dv = Double.longBitsToDouble(conv.doubles.get(i));
            b.append("(jdouble)").append(doubleLiteral(dv));
        }
        b.append("};\nconst jint fnj_double_count = ").append(conv.doubles.size()).append(";\n");

        b.append("const jint fnj_clss[] = {");
        if (conv.classes.isEmpty()) b.append('0');
        else for (int i = 0; i < conv.classes.size(); i++) b.append(i > 0 ? "," : "").append(conv.classes.get(i));
        b.append("};\nconst jint fnj_cls_count = ").append(conv.classes.size()).append(";\n\n");

        b.append("const fnj_exc fnj_excs[] = {\n");
        if (conv.exceptions.isEmpty()) b.append("{0}\n");
        else for (Integer[] e : conv.exceptions)
            b.append('{').append(e[0]).append(',').append(e[1]).append(',').append(e[2]).append(',').append(e[3]).append("},\n");
        b.append("};\nconst jint fnj_exc_count = ").append(conv.exceptions.size()).append(";\n\n");

        // remap base lookup per defIdx
        int[] remapBaseByDef = new int[conv.methodDefs.size()];
        for (ClassRec cr : classRecs)
            for (Integer[] n : cr.natives) remapBaseByDef[n[2]] = cr.remapBase;

        // byte offset of each code blob inside the concatenated stream (+4 for the magic prefix)
        int[] blobOffsets = new int[conv.codeBlobs.size()];
        {
            int off = 4;
            for (int i = 0; i < conv.codeBlobs.size(); i++) { blobOffsets[i] = off; off += conv.codeBlobs.get(i).length; }
        }

        b.append("const fnj_mdef fnj_mdefs[] = {\n");
        for (int i = 0; i < conv.methodDefs.size(); i++) {
            Integer[] d = conv.methodDefs.get(i);
            int retKind = Descriptor.sortOf(new String(conv.str.strings.get(d[2]), java.nio.charset.StandardCharsets.ISO_8859_1)
                    .replace('\0', ' '), 1);
            b.append('{').append(d[0]).append(',').append(d[1]).append(',').append(d[2]).append(',').append(d[3])
             .append(',').append(retKind).append(',').append(blobOffsets[d[4]]).append(',').append(d[5])
             .append(',').append(d[6]).append(',').append(d[7]).append(',').append(d[8]).append(',').append(d[9])
             .append(',').append(remapBaseByDef[i]).append("},\n");
        }
        b.append("};\nconst jint fnj_mdef_count = ").append(conv.methodDefs.size()).append(";\n\n");

        b.append("const jint fnj_remaps[] = {");
        if (conv.remaps.isEmpty()) b.append('0');
        else for (int i = 0; i < conv.remaps.size(); i++) {
            if (i % 16 == 0) b.append("\n");
            b.append(conv.remaps.get(i)).append(',');
        }
        b.append("\n};\n\n");

        b.append("const unsigned char fnj_blob[] = {\n");
        emitBytes(b, codeBlob.ciphertext);
        b.append("};\nconst jint fnj_blob_len = ").append(codeBlob.ciphertext.length).append(";\n\n");

        b.append("const unsigned char fnj_key[32] = {\n");
        emitBytes(b, codeKeyMasked);
        b.append("};\nconst uint32_t fnj_key_mask = ").append(Integer.toUnsignedString(codeKeyMask)).append("u;\n");
        b.append("const unsigned char fnj_nonce[12] = {\n");
        emitBytes(b, codeNonce);
        b.append("};\nconst unsigned char fnj_blob_tag[16] = {\n");
        emitBytes(b, codeBlob.tag);
        b.append("};\n\n");

        // ---- Tier 2 Native Register VM (FNJV) AEAD blob & expected clean integrity token ----
        b.append("const jint fnj_nvm_count = ").append(nvmCount).append(";\n");
        if (nvmBlob != null && nvmBlob.ciphertext.length > 0) {
            b.append("const unsigned char fnj_nvm_blob[] = {\n");
            emitBytes(b, nvmBlob.ciphertext);
            b.append("};\nconst jint fnj_nvm_blob_len = ").append(nvmBlob.ciphertext.length).append(";\n");
            b.append("const unsigned char fnj_nvm_tag[16] = {\n");
            emitBytes(b, nvmBlob.tag);
            b.append("};\n");
        } else {
            b.append("const unsigned char fnj_nvm_blob[] = {0};\nconst jint fnj_nvm_blob_len = 0;\n");
            b.append("const unsigned char fnj_nvm_tag[16] = {0};\n");
        }
        b.append("const unsigned char fnj_nvm_key[32] = {\n");
        emitBytes(b, nvmKeyMasked);
        b.append("};\nconst uint32_t fnj_nvm_key_mask = ").append(Integer.toUnsignedString(nvmKeyMask)).append("u;\n");
        b.append("const unsigned char fnj_nvm_nonce[12] = {\n");
        emitBytes(b, nvmNonce);
        b.append("};\n");
        long expectedTok = expectedIntegrityToken(codeKeyMask, strKeyMask, nvmKeyMask);
        b.append("const uint64_t fnj_expected_integrity_token = ")
         .append(Long.toUnsignedString(expectedTok)).append("ULL;\n\n");

        // ---- stubs / Tier 1 Direct Native functions ----
        for (int i = 0; i < conv.methodDefs.size(); i++) {
            String direct = directFunctions.get(i);
            if (direct != null) b.append(direct).append('\n');
            else emitStub(b, i);
        }

        // ---- registration (resolved from AEAD-decrypted string table at runtime via indirect JNIEnv) ----
        for (int ci = 0; ci < classRecs.size(); ci++) {
            ClassRec cr = classRecs.get(ci);
            b.append("static jint fnj_reg_").append(ci).append("(JNIEnv* env, jclass cls) {\n");
            b.append("    JNINativeMethod m[").append(cr.natives.size()).append("];\n");
            for (int k = 0; k < cr.natives.size(); k++) {
                Integer[] n = cr.natives.get(k);
                b.append("    m[").append(k).append("].name = (char*)fnj_str_at(").append(n[0])
                 .append("); m[").append(k).append("].signature = (char*)fnj_str_at(").append(n[1])
                 .append("); m[").append(k).append("].fnPtr = (void*)fnj_fn_").append(n[2]).append(";\n");
            }
            b.append("    return fnj_register_natives(env, cls, m, ").append(cr.natives.size()).append(");\n}\n");
        }

        b.append("static const jint fnj_reg_name_idx[] = {\n");
        if (classRecs.isEmpty()) b.append("-1\n");
        else for (ClassRec cr : classRecs) b.append(cr.nameStr).append(",\n");
        b.append("};\n");
        b.append("typedef jint (*fnj_reg_fn)(JNIEnv*, jclass);\n");
        b.append("static const fnj_reg_fn fnj_reg_fns[] = {\n");
        if (classRecs.isEmpty()) b.append("NULL\n");
        else for (int ci = 0; ci < classRecs.size(); ci++) b.append("fnj_reg_").append(ci).append(",\n");
        b.append("};\n\n");

        b.append("JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {\n")
         .append("    JNIEnv* env;\n")
         .append("    (void)reserved;\n")
         .append("    if ((*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_8) != JNI_OK) return JNI_ERR;\n")
         .append("    if (fnj_init(env) != 0) return JNI_ERR;\n")
         .append("    return JNI_VERSION_1_8;\n")
         .append("}\n\n");

        b.append("JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void* reserved) {\n")
         .append("    JNIEnv* env; (void)reserved;\n")
         .append("    if ((*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_8) == JNI_OK) fnj_dispose(env);\n")
         .append("}\n\n");

        b.append("JNIEXPORT jlong JNICALL Java_")
         .append(LOADER_CLASS.replace('/', '_'))
         .append("_envelope0(JNIEnv* env, jclass clazz) {\n")
         .append("    (void)env; (void)clazz;\n")
         .append("    return (jlong)fnj_integrity_state();\n")
         .append("}\n\n");

        b.append("JNIEXPORT void JNICALL Java_")
         .append(LOADER_CLASS.replace('/', '_'))
         .append("_registerNatives1(JNIEnv* env, jclass clazz, jobject target) {\n")
         .append("    (void)clazz;\n")
         .append("    if (!target) return;\n")
         .append("    fnj_bind_owner_class(env, (jclass)target);\n")
         .append("    jclass ccls = (*env)->GetObjectClass(env, target);\n")
         .append("    if (!ccls || (*env)->ExceptionCheck(env)) return;\n")
         .append("    jmethodID gm = (*env)->GetMethodID(env, ccls, \"getName\", \"()Ljava/lang/String;\");\n")
         .append("    jstring nm;\n    const char* u;\n    jint i;\n    jint found = -1;\n")
         .append("    if ((*env)->ExceptionCheck(env)) return;\n")
         .append("    if (!gm) return;\n")
         .append("    nm = (jstring)(*env)->CallObjectMethod(env, target, gm);\n")
         .append("    if ((*env)->ExceptionCheck(env)) return;\n")
         .append("    if (!nm) return;\n")
         .append("    u = (*env)->GetStringUTFChars(env, nm, NULL);\n")
         .append("    if (!u) return;\n")
         .append("    for (i = 0; i < ").append(classRecs.size()).append("; i++) {\n")
         .append("        const char* expected = fnj_str_at(fnj_reg_name_idx[i]); jint k = 0;\n")
         .append("        while (u[k] && expected[k] && (u[k] == '.' ? '/' : u[k]) == expected[k]) k++;\n")
         .append("        if (!u[k] && !expected[k]) { found = i; break; }\n")
         .append("    }\n")
         .append("    (*env)->ReleaseStringUTFChars(env, nm, u);\n")
         .append("    if (found >= 0 && fnj_reg_fns[found](env, target) != 0 && !(*env)->ExceptionCheck(env)) {\n")
         .append("        jclass err = (*env)->FindClass(env, \"java/lang/UnsatisfiedLinkError\");\n")
         .append("        if (err) (*env)->ThrowNew(env, err, \"RegisterNatives failed\");\n")
         .append("    }\n")
         .append("}\n");

        return b.toString();
    }

    private void emitStub(StringBuilder b, int defIdx) {
        Integer[] d = conv.methodDefs.get(defIdx);
        String desc = new String(conv.str.strings.get(d[2]), java.nio.charset.StandardCharsets.ISO_8859_1).replace('\0', ' ');
        int retKind = Descriptor.sortOf(desc, 1);
        int[] params = Descriptor.paramKinds(desc);
        boolean isStatic = d[3] != 0;
        String ret = retCType(retKind);
        b.append("static ").append(ret).append(" fnj_fn_").append(defIdx)
         .append("(JNIEnv* env, ").append(isStatic ? "jclass" : "jobject").append(" th");
        for (int k = 0; k < params.length; k++)
            b.append(", ").append(Descriptor.cParamType(params[k])).append(" a").append(k);
        b.append(") {\n    jvalue av[").append(Math.max(params.length, 1)).append("];\n");
        for (int k = 0; k < params.length; k++) {
            int k2 = params[k];
            String acc = k2 == 6 ? ".j" : k2 == 7 ? ".f" : k2 == 8 ? ".d" : k2 == 9 ? ".l" : ".i";
            String cast = k2 == 6 ? "(jlong)" : k2 == 9 ? "(jobject)" : "";
            b.append("    av[").append(k).append("]").append(acc).append(" = ").append(cast).append("a").append(k).append(";\n");
        }
        b.append("    fnj_result r = fnj_exec(env, ").append(defIdx).append(", th, av);\n");
        b.append("    (void)r.threw;\n");
        switch (retKind) {
            case 0: b.append("}\n"); break;
            case 1: b.append("    return (jboolean)(r.v.i & 1);\n}\n"); break;
            case 2: b.append("    return (jbyte)r.v.i;\n}\n"); break;
            case 3: b.append("    return (jchar)r.v.i;\n}\n"); break;
            case 4: b.append("    return (jshort)r.v.i;\n}\n"); break;
            case 5: b.append("    return r.v.i;\n}\n"); break;
            case 6: b.append("    return r.v.j;\n}\n"); break;
            case 7: b.append("    return r.v.f;\n}\n"); break;
            case 8: b.append("    return r.v.d;\n}\n"); break;
            default: b.append("    return r.v.l;\n}\n"); break;
        }
    }

    private static String retCType(int retKind) {
        switch (retKind) {
            case 1: return "jboolean";
            case 2: return "jbyte";
            case 3: return "jchar";
            case 4: return "jshort";
            case 5: return "jint";
            case 6: return "jlong";
            case 7: return "jfloat";
            case 8: return "jdouble";
            case 9: return "jobject";
            default: return "void";
        }
    }

    /** Exact C literals for special float/double values (NAN/INFINITY come from math.h). */
    static String floatLiteral(float f) {
        if (Float.isNaN(f)) return "NAN";
        if (Float.isInfinite(f)) return f > 0 ? "INFINITY" : "(-INFINITY)";
        return Double.toHexString(f);
    }

    static String doubleLiteral(double d) {
        if (Double.isNaN(d)) return "NAN";
        if (Double.isInfinite(d)) return d > 0 ? "INFINITY" : "(-INFINITY)";
        return Double.toHexString(d);
    }

    /** 3-digit octal escaping so generated string literals are byte-exact and unambiguous. */
    static String strLiteral(byte[] s) {
        StringBuilder b = new StringBuilder(s.length * 4 + 2);
        b.append('"');
        for (byte v : s) {
            int c = v & 0xFF;
            if (c >= 0x20 && c < 0x7F && c != '"' && c != '\\' && c != '?') b.append((char) c);
            else b.append('\\').append(String.format("%03o", c));
        }
        b.append('"');
        return b.toString();
    }

    private static void emitBytes(StringBuilder b, byte[] data) {
        for (int i = 0; i < data.length; i++) {
            if (i % 20 == 0) b.append(i > 0 ? "\n" : "");
            b.append((int) (data[i] & 0xFF)).append(',');
        }
        b.append("\n");
    }
}
