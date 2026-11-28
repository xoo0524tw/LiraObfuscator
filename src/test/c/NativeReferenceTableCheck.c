/* Exercise the production implementation with opaque mock JNI handles. */
#include "jnic_interp.c"
#include <stdio.h>

static int checks, deleted;
static int protect_full_set = 1;
static jobject last_deleted;
static void check(int ok, const char* message) {
    checks++;
    if (!ok) { fprintf(stderr, "FAIL: %s\n", message); exit(1); }
}
static void JNICALL drop(JNIEnv* env, jobject value) {
    if (protect_full_set)
        check((uintptr_t)value < 0x10000 || (uintptr_t)value >= 0x10000 + 2 * FNJ_MAX_SLOTS * 16,
              "never delete one of the 512 live handles");
    (void)env; deleted++; last_deleted = value;
}
static jobject handle(uintptr_t index) { return (jobject)(index * 16 + 0x10000); }

#if defined(__GNUC__) || defined(__clang__)
#define NOINLINE __attribute__((noinline))
#else
#define NOINLINE
#endif
static uintptr_t inside_stack;
static int pushes, pops, throws;
static NOINLINE jint JNICALL push_frame(JNIEnv* env, jint capacity) {
    volatile unsigned char marker = 0;
    (void)env;
    inside_stack = (uintptr_t)&marker;
    check(capacity == 1024, "JNI local frame capacity unchanged");
    pushes++;
    return 0;
}
static jobject JNICALL pop_frame(JNIEnv* env, jobject result) { (void)env; pops++; return result; }
static jclass JNICALL find_error(JNIEnv* env, const char* name) {
    (void)env; check(!strcmp(name, "java/lang/InternalError"), "invalid frame metadata error kind");
    return (jclass)handle(95000);
}
static jint JNICALL throw_error(JNIEnv* env, jclass cls, const char* message) {
    (void)env; (void)cls;
    check(!strcmp(message, "fnj: invalid frame limits"), "invalid frame metadata diagnostic");
    throws++; return 0;
}
static NOINLINE uintptr_t activation_size(JNIEnv* env, jint index) {
    volatile unsigned char marker = 0;
    fnj_result (*volatile invoke)(JNIEnv*, jint, jobject, jvalue*) = fnj_exec;
    uintptr_t caller_stack = (uintptr_t)&marker;
    fnj_result result = invoke(env, index, NULL, NULL);
    check(!result.threw && result.v.j == 0, "void native entry succeeds");
    check(caller_stack > inside_stack, "x64 stack direction");
    return caller_stack - inside_stack;
}

static void check_nvm_entry_signature(void) {
    uint32_t params[] = { 9u, 5u, (1u << 16) | 9u };
    const char* descriptor = "(I[Ljava/lang/String;)J";
    fnj_nvm_prog program = { .retKind=6u, .wCount=1u, .rCount=2u, .paramCount=3u, .paramSpecs=params };
    fnj_mdef method = { .retKind=6 };
    check(fnj_nvm_entry_matches(&program, &method, descriptor), "FNJV entry matches receiver and int/reference parameters");
    check(!fnj_nvm_entry_matches(&program, &method, "(I)J"), "FNJV entry rejects inconsistent parameter counts");
    check(!fnj_nvm_entry_matches(&program, &method, "(J[Ljava/lang/String;)J"), "FNJV entry rejects inconsistent parameter kinds");
    check(!fnj_nvm_entry_matches(&program, &method, "(I[Ljava/lang/String;)I"), "FNJV entry rejects inconsistent return kinds");
    method.isStatic = 1;
    check(!fnj_nvm_entry_matches(&program, &method, descriptor), "FNJV entry rejects inconsistent static flags");
    method.isStatic = 0;
    params[0] = 5u;
    check(!fnj_nvm_entry_matches(&program, &method, descriptor), "FNJV entry requires a reference receiver");

    char arrayDesc[258];
    memset(arrayDesc, '[', 256);
    arrayDesc[256] = 'I';
    arrayDesc[257] = '\0';
    const char* dp = arrayDesc + 1;
    check(fnj_desc_type_sort(&dp) == 9u && *dp == '\0', "FNJV descriptor accepts exactly 255 array dimensions");
    dp = arrayDesc;
    check(fnj_desc_type_sort(&dp) == 255u, "FNJV descriptor rejects more than 255 array dimensions");
}

int main(void) {
    struct JNINativeInterface_ functions = {0};
    functions.DeleteLocalRef = drop;
    JNIEnv env = &functions;
    struct {
        jobject values[FNJ_REF_LIMIT + 2];
        uintptr_t canary;
    } table;
    table.canary = UINT64_C(0x76543210abcdef98);
    jobject* refs = table.values;
    fnj_slot stack[FNJ_MAX_SLOTS] = {{0}}, locals[FNJ_MAX_SLOTS] = {{0}};
    const jint live = 2 * FNJ_MAX_SLOTS;
    check(FNJ_REF_LIMIT >= live + 2, "sweep must make progress with all slots live");
    for (jint i = 0; i < FNJ_MAX_SLOTS; i++) {
        stack[i].l = handle(i); locals[i].l = handle(FNJ_MAX_SLOTS + i);
    }
    for (jint i = 0; i < live; i++) refs[i] = handle(i);
    jint refCount = live;
    for (int round = 0; round < 128; round++) {
        FNJ_OWN(handle(10000 + round * 2));
        FNJ_OWN(handle(10001 + round * 2));
        check(refCount <= FNJ_REF_LIMIT + 2, "temporary roots fit");
        refCount = fnj_sweep(&env, refs, refCount, stack, FNJ_MAX_SLOTS, locals, FNJ_MAX_SLOTS);
        check(refCount == live, "all 512 live handles retained");
        check(deleted == (round + 1) * 2, "only the two dead temporaries deleted");
        for (jint i = 0; i < live; i++) check(refs[i] == handle(i), "live handle identity retained");
        check(table.canary == UINT64_C(0x76543210abcdef98), "reference table canary");
    }
    jint dead_before_boundary = 0;
    while (refCount < FNJ_REF_LIMIT - 1) { FNJ_OWN(handle(20000 + dead_before_boundary)); dead_before_boundary++; }
    check(refCount == FNJ_REF_LIMIT - 1, "begin bytecode just below sweep threshold");
    FNJ_OWN(handle(30000)); FNJ_OWN(handle(30001));
    check(refCount <= FNJ_REF_LIMIT + 2, "two owned handles below threshold fit");
    check(fnj_sweep(&env, refs, refCount, stack, FNJ_MAX_SLOTS, locals, FNJ_MAX_SLOTS) == live, "boundary sweep retains full live set");
    check(deleted == 128 * 2 + dead_before_boundary + 2, "boundary sweep deletes only dead handles");
    check(table.canary == UINT64_C(0x76543210abcdef98), "boundary write canary");

    protect_full_set = 0;
    memset(stack, 0, sizeof(stack)); memset(locals, 0, sizeof(locals));
    refs[0] = handle(1); refs[1] = handle(2);
    stack[0].l = refs[0]; locals[0].l = refs[1]; deleted = 0;
    check(fnj_sweep(&env, refs, 2, stack, 1, locals, 1) == 2 && deleted == 0, "distinct alias handles independently rooted");
    stack[0].j = 0;
    check(fnj_sweep(&env, refs, 2, stack, 1, locals, 1) == 1 && deleted == 1 && last_deleted == handle(1), "delete only the dead alias handle");
    locals[0].j = (jlong)(uintptr_t)handle(2);
    check(fnj_sweep(&env, refs, 1, stack, 1, locals, 1) == 1, "primitive bits conservatively retain a handle");
    locals[0].j = 0; stack[0].l = handle(90000); /* borrowed, absent from refs */
    check(fnj_sweep(&env, refs, 1, stack, 1, locals, 1) == 0 && deleted == 2, "borrowed root is never deleted");
    check(last_deleted == handle(2), "owned handle deletion identity");

    functions.PushLocalFrame = push_frame; functions.PopLocalFrame = pop_frame;
    functions.FindClass = find_error; functions.ThrowNew = throw_error;
    static unsigned char code[] = {0xb1}; /* return */
    static const char* test_strs[] = { "()V", "(ILjava/lang/String;)J", "I", "(I)I", "()J", "test/Mock", "mock" };
    g_code = code; g_strs = test_strs; atomic_store_explicit(&g_inited, 1, memory_order_release);
    uintptr_t tiny = activation_size(&env, 0), maximum = activation_size(&env, 1);
    printf("Native frame samples: tiny=%llu, maximum=%llu bytes\n", (unsigned long long)tiny, (unsigned long long)maximum);
    fflush(stdout);
    check(tiny < 11000, "tiny native entry stack budget");
    check(maximum > tiny + 3500 && maximum < 16000, "declared maximum frame retains full slot capacity");
    check(pushes == 2 && pops == 2 && !fnj_get_ctx(), "native entry cleanup restores context");
    for (jint index = 2; index < 6; index++) {
        fnj_result rejected = fnj_exec(&env, index, NULL, NULL);
        check(rejected.threw && pushes == 2, "invalid shape rejected before variable allocation/JNI frame");
    }
    check(throws == 4, "all invalid stack/local shapes throw");

    /* RFC 8439 Section 2.8.2 ChaCha20-Poly1305 AEAD Known Answer Test & tamper rejection */
    {
        static const uint8_t rfc_key[32] = {
            0x80,0x81,0x82,0x83,0x84,0x85,0x86,0x87,0x88,0x89,0x8a,0x8b,0x8c,0x8d,0x8e,0x8f,
            0x90,0x91,0x92,0x93,0x94,0x95,0x96,0x97,0x98,0x99,0x9a,0x9b,0x9c,0x9d,0x9e,0x9f
        };
        static const uint8_t rfc_nonce[12] = {
            0x07,0x00,0x00,0x00,0x40,0x41,0x42,0x43,0x44,0x45,0x46,0x47
        };
        static const uint8_t rfc_aad[12] = {
            0x50,0x51,0x52,0x53,0xc0,0xc1,0xc2,0xc3,0xc4,0xc5,0xc6,0xc7
        };
        static const char rfc_plain[] =
            "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.";
        static const uint8_t rfc_expected_tag[16] = {
            0x1a,0xe1,0x0b,0x59,0x4f,0x09,0xe2,0x6a,0x7e,0x90,0x2e,0xcb,0xd0,0x60,0x06,0x91
        };
        size_t plen = sizeof(rfc_plain) - 1;
        uint8_t buf[128], ct_copy[128], tag[16], otk[32];
        uint32_t st[16], blk[16];
        memcpy(buf, rfc_plain, plen);
        fnj_chacha20(buf, plen, rfc_key, rfc_nonce, 1u);
        fnj_chacha20_init(st, rfc_key, rfc_nonce, 0u);
        fnj_chacha20_block(blk, st);
        for (int i = 0; i < 8; i++) fnj_put_le32(otk + i * 4, blk[i]);
        fnj_poly1305_aead_tag(tag, otk, rfc_aad, sizeof(rfc_aad), buf, plen);
        check(memcmp(tag, rfc_expected_tag, 16) == 0, "RFC 8439 2.8.2 AEAD tag matches");
        memcpy(ct_copy, buf, plen);

        /* Tamper rejection: ciphertext flip must fail WITHOUT mutating buffer */
        ct_copy[0] ^= 0x01;
        check(fnj_aead_open(ct_copy, plen, rfc_aad, sizeof(rfc_aad), tag, rfc_key, rfc_nonce) != 0,
              "AEAD rejects tampered ciphertext");
        check(ct_copy[0] == (uint8_t)(buf[0] ^ 0x01), "AEAD does not decrypt on tag failure");

        /* Tamper rejection: AAD flip must fail */
        uint8_t bad_aad[12];
        memcpy(bad_aad, rfc_aad, sizeof(rfc_aad));
        bad_aad[5] ^= 0x80;
        memcpy(ct_copy, buf, plen);
        check(fnj_aead_open(ct_copy, plen, bad_aad, sizeof(bad_aad), tag, rfc_key, rfc_nonce) != 0,
              "AEAD rejects tampered AAD");

        /* Tamper rejection: tag flip must fail */
        uint8_t bad_tag[16];
        memcpy(bad_tag, tag, 16);
        bad_tag[15] ^= 0x40;
        memcpy(ct_copy, buf, plen);
        check(fnj_aead_open(ct_copy, plen, rfc_aad, sizeof(rfc_aad), bad_tag, rfc_key, rfc_nonce) != 0,
              "AEAD rejects tampered tag");

        /* Valid AEAD open restores exact plaintext */
        memcpy(ct_copy, buf, plen);
        check(fnj_aead_open(ct_copy, plen, rfc_aad, sizeof(rfc_aad), tag, rfc_key, rfc_nonce) == 0,
              "AEAD accepts authentic ciphertext");
        check(memcmp(ct_copy, rfc_plain, plen) == 0, "AEAD open restores exact plaintext");

        /* Key masking roundtrip */
        uint32_t kmask = 0xA5C35A3Cu;
        unsigned char masked[32];
        uint8_t unmasked[32];
        for (int i = 0; i < 32; i++) masked[i] = (unsigned char)(rfc_key[i] ^ ((kmask >> ((i & 3) * 8)) & 0xFFu));
        fnj_unmask_key(unmasked, masked, kmask);
        check(memcmp(unmasked, rfc_key, 32) == 0, "masked key unmasking matches Java BlobPacker.maskKey");
    }

    /* S3 indirect JNIEnv table, agent detector, and Tier 1 AOT helper checks */
    {
        fnj_jtbl_init(&env);
        check(atomic_load_explicit(&g_jtbl_ready, memory_order_acquire) == 1, "indirect JNIEnv table initialized");
        check(fnj_jfn(FNJ_J_FIND_CLASS) == (void*)find_error, "indirect FindClass unmask matches");
        check(fnj_jfn(FNJ_J_PUSH_LOCAL_FRAME) == (void*)push_frame, "indirect PushLocalFrame unmask matches");
        check(fnj_jfn(FNJ_J_ALLOC_OBJECT) == NULL, "unset indirect JNI slot returns NULL");
        check(fnj_aot_mba_zero() == 0u, "MBA runtime zero is 0");
        (void)fnj_detect_agents();
        check(fnj_aot_idiv(INT32_MIN, -1) == INT32_MIN, "AOT idiv MIN_VALUE/-1 wraps");
        check(fnj_aot_irem(INT32_MIN, -1) == 0, "AOT irem MIN_VALUE%-1 is 0");
        check(fnj_aot_ldiv(INT64_MIN, -1) == INT64_MIN, "AOT ldiv MIN_VALUE/-1 wraps");
        check(fnj_aot_lrem(INT64_MIN, -1) == 0, "AOT lrem MIN_VALUE%-1 is 0");
        check(fnj_aot_ishr(-16, 2) == -4, "AOT ishr arithmetic right shift");
        check(fnj_aot_lshr(-16LL, 2) == -4LL, "AOT lshr arithmetic right shift");
        check(fnj_aot_f2i(NAN) == 0 && fnj_aot_d2i(NAN) == 0, "AOT NaN to int is 0");
        check(fnj_aot_f2l(NAN) == 0 && fnj_aot_d2l(NAN) == 0, "AOT NaN to long is 0");
        check(fnj_aot_d2i(1e30) == INT32_MAX && fnj_aot_d2i(-1e30) == INT32_MIN, "AOT d2i clamps");
        check(fnj_aot_d2l(1e30) == INT64_MAX && fnj_aot_d2l(-1e30) == INT64_MIN, "AOT d2l clamps");

        jobject aot_live_a = handle(500), aot_live_b = handle(501);
        jobject* live_slots[2] = { &aot_live_a, &aot_live_b };
        jobject owned[4] = { handle(500), handle(502), handle(501), handle(503) };
        jint owned_n = 4;
        deleted = 0;
        fnj_aot_sweep(&env, owned, &owned_n, live_slots, 2);
        check(owned_n == 2 && deleted == 2, "AOT sweep deletes only dead local refs");

        /* C3 regression: dynamic fnj_ref_tracker grows past 256 simultaneously live refs without overflow */
        {
            fnj_ref_tracker trk;
            fnj_trk_init(&trk);
            jobject liveBank[350];
            for (int i = 0; i < 350; i++) liveBank[i] = handle(60000 + i);
            deleted = 0;
            for (int i = 0; i < 350; i++) {
                check(fnj_trk_own_bank(&env, &trk, liveBank[i], liveBank, 350u) == 0, "tracker owns >256 live refs");
            }
            check(trk.count == 350 && trk.cap >= 350 && trk.items != trk.inlineBuf, "tracker grew dynamically on heap");
            /* Dedup: re-owning an existing live ref must not increase count */
            check(fnj_trk_own_bank(&env, &trk, liveBank[10], liveBank, 350u) == 0 && trk.count == 350, "tracker deduplicates refs");
            /* Add dead temporaries and force sweep by filling past capacity */
            int deadAdded = 0;
            while (trk.count < trk.cap) {
                check(fnj_trk_own_bank(&env, &trk, handle(70000 + deadAdded), liveBank, 350u) == 0, "tracker owns dead temp");
                deadAdded++;
            }
            check(fnj_trk_own_bank(&env, &trk, handle(79999), liveBank, 350u) == 0, "sweep triggers at cap");
            check(deleted == deadAdded && trk.count == 351, "tracker sweeps dead temps while preserving all 350 live refs");
            fnj_trk_free(&trk);
        }

        /* C4 regression: fnj_ctx_suspend / fnj_ctx_restore isolates child frames from parent legacy context */
        {
            fnj_context outerCtx = { NULL, NULL };
#ifdef _WIN32
            unsigned long mockTls = TlsAlloc();
            check(mockTls != FNJ_TLS_INVALID, "mock Win32 TLS allocated");
            atomic_store_explicit(&g_ctx_tls, mockTls, memory_order_release);
#endif
            fnj_set_ctx(&outerCtx);
            check(fnj_get_ctx() == &outerCtx, "outer context active before suspend");
            void* saved = fnj_ctx_suspend();
            check(saved == (void*)&outerCtx && fnj_get_ctx() == NULL, "suspend clears TLS context");
            fnj_ctx_restore(saved);
            check(fnj_get_ctx() == &outerCtx, "restore recovers outer context");
            fnj_set_ctx(NULL);
#ifdef _WIN32
            atomic_store_explicit(&g_ctx_tls, FNJ_TLS_INVALID, memory_order_release);
            TlsFree(mockTls);
#endif
        }
        check(fnj_detect_agents() == 0u, "clean C test process reports zero agents");
    }

    /* S4 Tier 2 Native Register VM (FNJV ABI v1) loader bounds, superinstructions, and silent poisoning */
    {
        enum { SUM_DEF = 6, CALL_DEF = 7, CALLER_STR = 5 };
        check_nvm_entry_signature();
        /* Reject malformed / truncated / bad-magic FNJV buffers */
        unsigned char bad[16] = { 'B', 'A', 'D', '!', 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
        check(fnj_nvm_load_buffer(bad, 16, 0) != 0, "FNJV rejects short/bad-magic buffer");

        /* Build a valid 1-method FNJV buffer with permuted opcodes + rolling keystream:
         * int sumTo(int n):
         *   w0 = param n, w1 = acc (0), w2 = i (0)
         *   pc=0:  CONST_I32 w1, 0           (2 words: 0..1)
         *   pc=2:  CONST_I32 w2, 0           (2 words: 2..3)
         *   pc=4:  IADD w1, w1, w2           (2 words: 4..5)
         *   pc=6:  IINC_IFLT w2, w2, w0, +1, -> pc=4  (4 words: 6..9)
         *   pc=10: IADD_IMM w1, w1, 7        (3 words: 10..12)
         *   pc=13: RET_W w1                  (1 word: 13)
         */
        uint32_t opMask = 0x5A3C1975u;
        uint32_t mkey = 0x13579BDFu;
        uint8_t perm[256], inv[256];
        for (int i = 0; i < 256; i++) { perm[i] = (uint8_t)((i * 37 + 19) & 0xFF); inv[i] = 0xFFu; }
        for (int op = 0; op < (int)FNJ_NVM_OP_COUNT; op++) inv[perm[op]] = (uint8_t)op;

        uint32_t raw[14];
        raw[0]  = (uint32_t)perm[3]  | (1u << 16);                 /* CONST_I32 w1 */
        raw[1]  = 0u;
        raw[2]  = (uint32_t)perm[3]  | (2u << 16);                 /* CONST_I32 w2 */
        raw[3]  = 0u;
        raw[4]  = (uint32_t)perm[9]  | (1u << 16);                 /* IADD w1 */
        raw[5]  = 1u | (2u << 16);                                 /* w1 + w2 */
        raw[6]  = (uint32_t)perm[84] | (2u << 16);                 /* IINC_IFLT w2 */
        raw[7]  = 2u | (0u << 16);                                 /* src=w2, bound=w0 */
        raw[8]  = 1u;                                              /* imm=+1 */
        raw[9]  = 4u;                                              /* targetPc=4 */
        raw[10] = (uint32_t)perm[69] | (1u << 16);                 /* IADD_IMM w1 */
        raw[11] = 1u;                                              /* src=w1 */
        raw[12] = 7u;                                              /* imm=+7 */
        raw[13] = (uint32_t)perm[66] | (1u << 16);                 /* RET_W w1 */

        unsigned char fnjv[512];
        size_t pos = 0;
        fnjv[pos++] = 'F'; fnjv[pos++] = 'N'; fnjv[pos++] = 'J'; fnjv[pos++] = 'V';
        fnj_put_le32(fnjv + pos, 1u); pos += 4;
        fnj_put_le32(fnjv + pos, 1u); pos += 4;
        fnj_put_le32(fnjv + pos, opMask); pos += 4;
        for (uint32_t i = 0; i < 256u; i++) fnjv[pos++] = (unsigned char)(inv[i] ^ ((opMask + i * 31u) & 0xFFu));
        fnj_put_le32(fnjv + pos, SUM_DEF); pos += 4;
        fnj_put_le32(fnjv + pos, CALLER_STR); pos += 4;
        fnj_put_le32(fnjv + pos, 5u); pos += 4;   /* retKind=I */
        fnj_put_le32(fnjv + pos, FNJ_NVM_FLAG_STATIC); pos += 4;
        fnj_put_le32(fnjv + pos, 4u); pos += 4;   /* wCount */
        fnj_put_le32(fnjv + pos, 1u); pos += 4;   /* rCount */
        fnj_put_le32(fnjv + pos, mkey); pos += 4;
        fnj_put_le32(fnjv + pos, 1u); pos += 4;   /* paramCount */
        fnj_put_le32(fnjv + pos, 14u); pos += 4;  /* codeLen */
        fnj_put_le32(fnjv + pos, 0u); pos += 4;   /* const64Count */
        fnj_put_le32(fnjv + pos, 0u); pos += 4;   /* handlerCount */
        fnj_put_le32(fnjv + pos, (0u << 16) | 5u); pos += 4; /* param 0 -> w0, kind=I */
        size_t codeOff = pos;
        for (uint32_t pc = 0; pc < 14u; pc++) {
            fnj_put_le32(fnjv + pos, raw[pc] ^ fnj_nvm_ks(mkey, pc));
            pos += 4;
        }

        /* Bad jump target (mid-instruction pc=5) must be rejected before execution */
        unsigned char badJump[512];
        memcpy(badJump, fnjv, pos);
        fnj_put_le32(badJump + codeOff + 9u * 4u, 5u ^ fnj_nvm_ks(mkey, 9u));
        check(fnj_nvm_load_buffer(badJump, (jint)pos, 1) != 0, "FNJV rejects mid-instruction branch target");

        /* Out-of-bounds register index (w[99] with wCount=4) must be rejected at load time */
        unsigned char badReg[512];
        memcpy(badReg, fnjv, pos);
        fnj_put_le32(badReg + codeOff + 0u, ((uint32_t)perm[3] | (99u << 16)) ^ fnj_nvm_ks(mkey, 0u));
        check(fnj_nvm_load_buffer(badReg, (jint)pos, 1) != 0, "FNJV rejects out-of-bounds register index");

        /* C5 regressions: non-terminating final op, invalid retKind, OOB callerStrIdx, mismatched RET_VOID, bad ALOAD sub */
        {
            unsigned char badEnd[512];
            memcpy(badEnd, fnjv, pos);
            fnj_put_le32(badEnd + codeOff + 13u * 4u, ((uint32_t)perm[0]) ^ fnj_nvm_ks(mkey, 13u));
            check(fnj_nvm_load_buffer(badEnd, (jint)pos, 1) != 0, "FNJV rejects non-terminating final instruction");

            unsigned char badRetOp[512];
            memcpy(badRetOp, fnjv, pos);
            fnj_put_le32(badRetOp + codeOff + 13u * 4u, ((uint32_t)perm[65]) ^ fnj_nvm_ks(mkey, 13u));
            check(fnj_nvm_load_buffer(badRetOp, (jint)pos, 1) != 0, "FNJV rejects RET_VOID in int-returning method");

            unsigned char badCaller[512];
            memcpy(badCaller, fnjv, pos);
            fnj_put_le32(badCaller + 272u + 4u, 99u); /* callerStrIdx out of range */
            check(fnj_nvm_load_buffer(badCaller, (jint)pos, 1) != 0, "FNJV rejects OOB callerStrIdx");

            unsigned char badRetKind[512];
            memcpy(badRetKind, fnjv, pos);
            fnj_put_le32(badRetKind + 272u + 8u, 10u); /* retKind = 10 > 9 */
            check(fnj_nvm_load_buffer(badRetKind, (jint)pos, 1) != 0, "FNJV rejects invalid retKind > 9");

            /* Duplicate defIdx across 2 programs must be rejected */
            size_t progBytes = pos - 272u;
            unsigned char dupFnjv[1024];
            memcpy(dupFnjv, fnjv, pos);
            fnj_put_le32(dupFnjv + 8u, 2u); /* progCount = 2 */
            memcpy(dupFnjv + pos, fnjv + 272u, progBytes);
            check(fnj_nvm_load_buffer(dupFnjv, (jint)(pos + progBytes), 2) != 0, "FNJV rejects duplicate defIdx");
        }

        /* Valid FNJV loads cleanly and executes exact sum(0..99) + 7 = 4957 */
        check(fnj_nvm_load_buffer(fnjv, (jint)pos, 1) == 0, "FNJV accepts valid permuted superinstruction program");
        atomic_store_explicit(&g_integrity_token, fnj_expected_integrity_token, memory_order_release);
        jvalue av[1]; av[0].i = 100;
        fnj_result clean = fnj_nvm_exec(&env, SUM_DEF, NULL, av);
        check(!clean.threw && clean.v.i == 4957, "Native VM executes IINC_IFLT + IADD_IMM accurately (4957)");

        /* H5 regression: fnj_nvm_exec refuses uninitialized runtime */
        atomic_store_explicit(&g_inited, 0, memory_order_release);
        fnj_result uninit = fnj_nvm_exec(NULL, SUM_DEF, NULL, av);
        check(uninit.threw == 1, "Native VM rejects execution when g_inited == 0");
        atomic_store_explicit(&g_inited, 1, memory_order_release);

        /* Silent key poisoning: 1-bit flip in g_integrity_token corrupts result without crashing */
        atomic_store_explicit(&g_integrity_token, fnj_expected_integrity_token ^ 1ULL, memory_order_release);
        fnj_result poisoned = fnj_nvm_exec(&env, SUM_DEF, NULL, av);
        check(!poisoned.threw && poisoned.v.i != 4957, "Native VM silently poisons output on tampered integrity token");
        atomic_store_explicit(&g_integrity_token, fnj_expected_integrity_token, memory_order_release);
        fnj_nvm_dispose();

        /* Signed SWITCH keys follow JVM int order, including keys below and above zero. */
        {
            uint32_t setW1 = (uint32_t)perm[3] | (1u << 16);
            uint32_t retW1 = (uint32_t)perm[66] | (1u << 16);
            uint32_t switchCode[] = {
                perm[64], 18u, 3u, (uint32_t)-7, 9u, 0u, 12u, 42u, 15u,
                setW1, 101u, retW1, setW1, 102u, retW1, setW1, 103u, retW1, setW1, 104u, retW1
            };
            unsigned char sbuf[512];
            memcpy(sbuf, fnjv, codeOff);
            uint32_t codeLen = sizeof(switchCode) / sizeof(switchCode[0]);
            fnj_put_le32(sbuf + 272u + 32u, codeLen);
            size_t spos = codeOff;
            for (uint32_t pc = 0; pc < codeLen; pc++) {
                fnj_put_le32(sbuf + spos, switchCode[pc] ^ fnj_nvm_ks(mkey, pc));
                spos += 4;
            }
            check(fnj_nvm_load_buffer(sbuf, (jint)spos, 1) == 0, "FNJV accepts signed SWITCH keys in increasing order");
            const jint keys[] = { -7, 0, 42, 99 };
            for (jint k = 0; k < 4; k++) {
                av[0].i = keys[k];
                fnj_result result = fnj_nvm_exec(&env, SUM_DEF, NULL, av);
                check(!result.threw && result.v.i == 101 + k, "FNJV SWITCH picks the matching case or default");
            }
            fnj_nvm_dispose();
        }

        /* FNJV CALL & FIELD ABI signature verification regressions */
        {
            /* Helper to build a 1-program FNJV buffer with custom code words and retKind=6 (J) */
            uint32_t callOk[6];
            /* CALL(op=58): sub = mode(2=static) | (rsort(6=J) << 2) = 26, dr=w0, w1=mref(0), w2=nArgs(2), arg0=(I<<16|w0), arg1=(L<<16|r0) */
            callOk[0] = (uint32_t)perm[58] | (26u << 8) | (0u << 16);
            callOk[1] = 0u; /* mref 0 */
            callOk[2] = 2u; /* nArgs = 2 */
            callOk[3] = (5u << 16) | 0u; /* arg0: I in w0 */
            callOk[4] = (9u << 16) | 0u; /* arg1: L in r0 */
            callOk[5] = (uint32_t)perm[66] | (0u << 16); /* RET_W w0 */

            unsigned char cbuf[512];
            size_t cpos = 0;
            cbuf[cpos++] = 'F'; cbuf[cpos++] = 'N'; cbuf[cpos++] = 'J'; cbuf[cpos++] = 'V';
            fnj_put_le32(cbuf + cpos, 1u); cpos += 4;
            fnj_put_le32(cbuf + cpos, 1u); cpos += 4;
            fnj_put_le32(cbuf + cpos, opMask); cpos += 4;
            for (uint32_t i = 0; i < 256u; i++) cbuf[cpos++] = (unsigned char)(inv[i] ^ ((opMask + i * 31u) & 0xFFu));
            fnj_put_le32(cbuf + cpos, CALL_DEF); cpos += 4;
            fnj_put_le32(cbuf + cpos, CALLER_STR); cpos += 4;
            fnj_put_le32(cbuf + cpos, 6u); cpos += 4;   /* retKind=J */
            fnj_put_le32(cbuf + cpos, FNJ_NVM_FLAG_STATIC); cpos += 4;
            fnj_put_le32(cbuf + cpos, 2u); cpos += 4;   /* wCount */
            fnj_put_le32(cbuf + cpos, 2u); cpos += 4;   /* rCount */
            fnj_put_le32(cbuf + cpos, mkey); cpos += 4;
            fnj_put_le32(cbuf + cpos, 0u); cpos += 4;   /* paramCount */
            fnj_put_le32(cbuf + cpos, 6u); cpos += 4;   /* codeLen */
            fnj_put_le32(cbuf + cpos, 0u); cpos += 4;   /* const64Count */
            fnj_put_le32(cbuf + cpos, 0u); cpos += 4;   /* handlerCount */
            size_t cCodeOff = cpos;
            for (uint32_t pc = 0; pc < 6u; pc++) {
                fnj_put_le32(cbuf + cpos, callOk[pc] ^ fnj_nvm_ks(mkey, pc));
                cpos += 4;
            }
            check(fnj_nvm_load_buffer(cbuf, (jint)cpos, 1) == 0, "FNJV accepts CALL matching target method signature");
            fnj_nvm_dispose();

            /* Bad return sort (rsort=I(5) vs target J(6)) */
            unsigned char badRet[512];
            memcpy(badRet, cbuf, cpos);
            fnj_put_le32(badRet + cCodeOff, ((uint32_t)perm[58] | ((2u | (5u << 2)) << 8)) ^ fnj_nvm_ks(mkey, 0u));
            check(fnj_nvm_load_buffer(badRet, (jint)cpos, 1) != 0, "FNJV rejects CALL return sort mismatch");

            /* Bad arg0 sort (J(6) instead of I(5)) */
            unsigned char badArgType[512];
            memcpy(badArgType, cbuf, cpos);
            fnj_put_le32(badArgType + cCodeOff + 3u * 4u, ((6u << 16) | 0u) ^ fnj_nvm_ks(mkey, 3u));
            check(fnj_nvm_load_buffer(badArgType, (jint)cpos, 1) != 0, "FNJV rejects CALL arg type mismatch");

            /* Bad arg count (nArgs=1 vs descriptor expecting 2 args; pad word4 with NOP) */
            unsigned char badArgCnt[512];
            memcpy(badArgCnt, cbuf, cpos);
            fnj_put_le32(badArgCnt + cCodeOff + 2u * 4u, 1u ^ fnj_nvm_ks(mkey, 2u));
            fnj_put_le32(badArgCnt + cCodeOff + 4u * 4u, ((uint32_t)perm[0]) ^ fnj_nvm_ks(mkey, 4u));
            check(fnj_nvm_load_buffer(badArgCnt, (jint)cpos, 1) != 0, "FNJV rejects CALL arg count mismatch");

            /* Bad GETFIELD sort (J(6) vs field descriptor I(5)) */
            uint32_t fldBad[4];
            fldBad[0] = (uint32_t)perm[56] | ((1u | (6u << 1)) << 8) | (0u << 16); /* static GETFIELD sort=6(J) */
            fldBad[1] = 0u;
            fldBad[2] = 0u; /* fref 0 (kind=5, "I") */
            fldBad[3] = (uint32_t)perm[66] | (0u << 16);
            unsigned char fbuf[512];
            memcpy(fbuf, cbuf, cCodeOff);
            fnj_put_le32(fbuf + 272u + 32u, 4u); /* codeLen = 4 */
            size_t fpos = cCodeOff;
            for (uint32_t pc = 0; pc < 4u; pc++) {
                fnj_put_le32(fbuf + fpos, fldBad[pc] ^ fnj_nvm_ks(mkey, pc));
                fpos += 4;
            }
            check(fnj_nvm_load_buffer(fbuf, (jint)fpos, 1) != 0, "FNJV rejects GETFIELD sort mismatch");

        }
    }

    printf("Native reference/frame/AEAD/S3/S4 checks passed: %d; max live=%d, threshold=%d, capacity=%d; tiny=%llu, maximum=%llu bytes\n",
           checks, live, FNJ_REF_LIMIT, FNJ_REF_LIMIT + 2, (unsigned long long)tiny, (unsigned long long)maximum);
    return 0;
}
