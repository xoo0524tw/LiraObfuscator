/* Lira native runtime - bytecode interpreter.
 * Executes the ORIGINAL method bytecode streams (verbatim; CP operands remapped per class
 * through fnj_remaps) on top of JNI. Stack/locals are fixed slot arrays; long/double occupy
 * two slots exactly like the JVM. Exceptions dispatch through each method's original table.
 * Build: C11. Only dependency: jni.h. */
#include "jnic_interp.h"
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include <stdatomic.h>

#ifdef _WIN32
__declspec(dllimport) void* __stdcall GetModuleHandleA(const char* lpModuleName);
__declspec(dllimport) int __stdcall IsDebuggerPresent(void);
__declspec(dllimport) unsigned long __stdcall TlsAlloc(void);
__declspec(dllimport) void* __stdcall TlsGetValue(unsigned long dwTlsIndex);
__declspec(dllimport) int __stdcall TlsSetValue(unsigned long dwTlsIndex, void* lpTlsValue);
__declspec(dllimport) int __stdcall TlsFree(unsigned long dwTlsIndex);
#elif defined(__APPLE__)
#include <unistd.h>
#include <sys/sysctl.h>
extern uint32_t _dyld_image_count(void);
extern const char* _dyld_get_image_name(uint32_t image_index);
#elif defined(__linux__)
#include <stdio.h>
#endif

#if defined(__GNUC__) || defined(__clang__)
#define FNJ_NOINLINE __attribute__((noinline))
#elif defined(_MSC_VER)
#define FNJ_NOINLINE __declspec(noinline)
#else
#define FNJ_NOINLINE
#endif

/* ---------------- caches ---------------- */

static unsigned char* g_code;
static unsigned char* g_str_buf;
static const char** g_strs;
static _Atomic(jclass)* g_classes;      /* weak globals, per StrTab index */
static _Atomic(jmethodID)* g_mids;      /* per method-ref slot */
static _Atomic(jfieldID)* g_fids;       /* per field-ref slot */
static _Atomic(jstring)* g_strings;     /* per StrTab index */
static _Atomic(jobject) g_owner_loader; /* weak global ref to owner ClassLoader for FindClass fallback */
static volatile uint32_t g_mba_zero = 0u; /* volatile opaque runtime zero defeating LLVM GlobalOpt constant folding */
static _Atomic(uint32_t) g_agent_flags;
static _Atomic(uint64_t) g_integrity_token;
static jclass g_boolArray;     /* [Z */
static jclass g_reflectArray;  /* java/lang/reflect/Array */
static jmethodID g_multiNew;
static jclass g_classClass;    /* java/lang/Class, for getComponentType */
static jmethodID g_getComponentType;
static jmethodID g_getClassLoader;
static jmethodID g_forName3;
static jmethodID g_getName;
static jmethodID g_getModifiers;
static _Atomic(uint32_t) g_nvm_recheck_ctr;
static _Atomic(jint) g_inited;
static atomic_flag g_init_lock = ATOMIC_FLAG_INIT;
typedef struct fnj_retired_weak { jclass weak; struct fnj_retired_weak* next; } fnj_retired_weak;
static fnj_retired_weak* g_retired_weaks;
static atomic_flag g_retired_lock = ATOMIC_FLAG_INIT;

/* Indirect masked JNIEnv dispatch table: defeats static fixed-offset JNIEnv lifter signatures. */
enum {
    FNJ_J_FIND_CLASS = 0,
    FNJ_J_GET_METHOD_ID,
    FNJ_J_GET_STATIC_METHOD_ID,
    FNJ_J_GET_FIELD_ID,
    FNJ_J_GET_STATIC_FIELD_ID,
    FNJ_J_REGISTER_NATIVES,
    FNJ_J_EXCEPTION_CHECK,
    FNJ_J_EXCEPTION_OCCURRED,
    FNJ_J_EXCEPTION_CLEAR,
    FNJ_J_THROW,
    FNJ_J_THROW_NEW,
    FNJ_J_IS_INSTANCE_OF,
    FNJ_J_IS_SAME_OBJECT,
    FNJ_J_ALLOC_OBJECT,
    FNJ_J_PUSH_LOCAL_FRAME,
    FNJ_J_POP_LOCAL_FRAME,
    FNJ_J_GET_ARRAY_LENGTH,
    FNJ_J_COUNT
};
static _Atomic(uintptr_t) g_jtbl[FNJ_J_COUNT];
static _Atomic(uintptr_t) g_jmask;
static _Atomic(jint) g_jtbl_ready;

static void fnj_jtbl_init(JNIEnv* env) {
    if (!env || !*env) return;
    const struct JNINativeInterface_* f = *env;
    uintptr_t seed = ((uintptr_t)(const void*)f) ^ ((uintptr_t)(const void*)&g_jtbl) ^ (uintptr_t)0x9E3779B97F4A7C15ULL;
    seed ^= seed >> 29; seed *= (uintptr_t)0xBF58476D1CE4E5B9ULL; seed ^= seed >> 32;
    if (seed == 0) seed = (uintptr_t)0xA5A55A5AF0F00F0FULL;
    atomic_store_explicit(&g_jmask, seed, memory_order_relaxed);
    #define FNJ_STORE_J(slot, fn) atomic_store_explicit(&g_jtbl[(slot)], (fn) ? ((uintptr_t)(const void*)(fn) ^ seed) : 0u, memory_order_relaxed)
    FNJ_STORE_J(FNJ_J_FIND_CLASS, f->FindClass);
    FNJ_STORE_J(FNJ_J_GET_METHOD_ID, f->GetMethodID);
    FNJ_STORE_J(FNJ_J_GET_STATIC_METHOD_ID, f->GetStaticMethodID);
    FNJ_STORE_J(FNJ_J_GET_FIELD_ID, f->GetFieldID);
    FNJ_STORE_J(FNJ_J_GET_STATIC_FIELD_ID, f->GetStaticFieldID);
    FNJ_STORE_J(FNJ_J_REGISTER_NATIVES, f->RegisterNatives);
    FNJ_STORE_J(FNJ_J_EXCEPTION_CHECK, f->ExceptionCheck);
    FNJ_STORE_J(FNJ_J_EXCEPTION_OCCURRED, f->ExceptionOccurred);
    FNJ_STORE_J(FNJ_J_EXCEPTION_CLEAR, f->ExceptionClear);
    FNJ_STORE_J(FNJ_J_THROW, f->Throw);
    FNJ_STORE_J(FNJ_J_THROW_NEW, f->ThrowNew);
    FNJ_STORE_J(FNJ_J_IS_INSTANCE_OF, f->IsInstanceOf);
    FNJ_STORE_J(FNJ_J_IS_SAME_OBJECT, f->IsSameObject);
    FNJ_STORE_J(FNJ_J_ALLOC_OBJECT, f->AllocObject);
    FNJ_STORE_J(FNJ_J_PUSH_LOCAL_FRAME, f->PushLocalFrame);
    FNJ_STORE_J(FNJ_J_POP_LOCAL_FRAME, f->PopLocalFrame);
    FNJ_STORE_J(FNJ_J_GET_ARRAY_LENGTH, f->GetArrayLength);
    #undef FNJ_STORE_J
    atomic_store_explicit(&g_jtbl_ready, 1, memory_order_release);
}

static void* fnj_jfn(int slot) {
    if (!atomic_load_explicit(&g_jtbl_ready, memory_order_acquire)) return NULL;
    uintptr_t enc = atomic_load_explicit(&g_jtbl[slot], memory_order_relaxed);
    if (!enc) return NULL;
    uintptr_t mask = atomic_load_explicit(&g_jmask, memory_order_relaxed);
    return (void*)(enc ^ mask);
}

uint32_t fnj_detect_agents(void) {
    uint32_t flags = 0u;
#ifdef _WIN32
    if (GetModuleHandleA("instrument.dll") != NULL) flags |= 1u;
    if (GetModuleHandleA("jdwp.dll") != NULL)       flags |= 2u;
    if (GetModuleHandleA("attach.dll") != NULL)     flags |= 4u;
    if (GetModuleHandleA("dt_socket.dll") != NULL || GetModuleHandleA("dt_shmem.dll") != NULL) flags |= 8u;
    if (IsDebuggerPresent() != 0)                   flags |= 16u;
#elif defined(__APPLE__)
    uint32_t count = _dyld_image_count();
    for (uint32_t i = 0; i < count; i++) {
        const char* name = _dyld_get_image_name(i);
        if (!name) continue;
        if (strstr(name, "libinstrument.dylib")) flags |= 1u;
        if (strstr(name, "libjdwp.dylib"))       flags |= 2u;
        if (strstr(name, "libattach.dylib"))     flags |= 4u;
        if (strstr(name, "libdt_socket.dylib"))  flags |= 8u;
    }
#ifdef P_TRACED
    {
        int mib[4] = { CTL_KERN, KERN_PROC, KERN_PROC_PID, (int)getpid() };
        struct kinfo_proc info;
        size_t size = sizeof(info);
        memset(&info, 0, sizeof(info));
        if (sysctl(mib, 4, &info, &size, NULL, 0) == 0 && (info.kp_proc.p_flag & P_TRACED) != 0) {
            flags |= 16u;
        }
    }
#endif
#elif defined(__linux__)
    {
        FILE* fp = fopen("/proc/self/maps", "r");
        if (fp) {
            char buf[1024 + 32 + 1];
            size_t carry = 0;
            size_t n;
            while ((n = fread(buf + carry, 1, 1024, fp)) > 0) {
                size_t total = carry + n;
                buf[total] = '\0';
                if (strstr(buf, "libinstrument.so")) flags |= 1u;
                if (strstr(buf, "libjdwp.so"))       flags |= 2u;
                if (strstr(buf, "libattach.so"))     flags |= 4u;
                if (strstr(buf, "libdt_socket.so"))  flags |= 8u;
                carry = total > 32 ? 32 : total;
                memmove(buf, buf + total - carry, carry);
            }
            fclose(fp);
        }
        FILE* sf = fopen("/proc/self/status", "r");
        if (sf) {
            char sline[256];
            while (fgets(sline, sizeof(sline), sf)) {
                if (strncmp(sline, "TracerPid:", 10) == 0) {
                    const char* p = sline + 10;
                    while (*p == ' ' || *p == '\t') p++;
                    if (strtol(p, NULL, 10) != 0) flags |= 16u;
                    break;
                }
            }
            fclose(sf);
        }
    }
#endif
    return flags;
}

static uint64_t fnj_compute_integrity_token(uint32_t af) {
    uint64_t tok = ((uint64_t)fnj_key_mask << 32) ^ (uint64_t)fnj_str_key_mask
                 ^ (((uint64_t)fnj_nvm_key_mask << 16) | ((uint64_t)fnj_nvm_key_mask >> 16))
                 ^ 0x4C49524153344F4BULL;
    tok ^= ((uint64_t)af << 48) ^ ((uint64_t)af * 0x9E3779B97F4A7C15ULL);
    return tok;
}

static void fnj_recheck_agents(void) {
    uint32_t af = fnj_detect_agents();
    if (af == 0u) return;
    uint32_t prev = atomic_fetch_or_explicit(&g_agent_flags, af, memory_order_acq_rel);
    uint32_t combined = prev | af;
    if (combined != prev) {
        atomic_store_explicit(&g_integrity_token, fnj_compute_integrity_token(combined), memory_order_release);
    }
}

uint64_t fnj_integrity_state(void) {
    fnj_recheck_agents();
    return atomic_load_explicit(&g_integrity_token, memory_order_acquire);
}

/* Each native invocation owns strong local class roots until its local frame is popped.
   Stack-linked contexts preserve callback/reentrant roots and never retain Java loaders
   after return. Weak global cache entries cannot pin the DLL's initiating loader.
   On Windows, use explicit Win32 TLS (TlsAlloc/TlsGetValue/TlsSetValue) instead of
   implicit PE _Thread_local so reflective in-memory PE loading requires no LdrLoadDll TLS slot. */
typedef struct fnj_context { struct fnj_context* previous; jclass* classes; } fnj_context;
#ifdef _WIN32
#define FNJ_TLS_INVALID 0xFFFFFFFFUL
static _Atomic(unsigned long) g_ctx_tls = FNJ_TLS_INVALID;
static inline fnj_context* fnj_get_ctx(void) {
    unsigned long idx = atomic_load_explicit(&g_ctx_tls, memory_order_acquire);
    return idx == FNJ_TLS_INVALID ? NULL : (fnj_context*)TlsGetValue(idx);
}
static inline void fnj_set_ctx(fnj_context* c) {
    unsigned long idx = atomic_load_explicit(&g_ctx_tls, memory_order_acquire);
    if (idx != FNJ_TLS_INVALID) TlsSetValue(idx, c);
}
#else
static _Thread_local fnj_context* g_context;
static inline fnj_context* fnj_get_ctx(void) { return g_context; }
static inline void fnj_set_ctx(fnj_context* c) { g_context = c; }
#endif

void* fnj_ctx_suspend(void) {
    fnj_context* prev = fnj_get_ctx();
    if (prev) fnj_set_ctx(NULL);
    return (void*)prev;
}

void fnj_ctx_restore(void* prev) {
    if (prev) fnj_set_ctx((fnj_context*)prev);
}

/* A Java method has at most 255 parameters and an array at most 255 dimensions, so these are
   provably sufficient rather than guessed headroom. The bounds are still checked at runtime:
   the descriptor and the dimension byte come from the constant pool, and JarRewriter.stripCode
   removes the Code attribute, so the JVM never verifies the original body. */
#define FNJ_MAX_ARGS 256
#define FNJ_MAX_DIMS 255

static void fnj_throw_by_name(JNIEnv* env, const char* cls, const char* msg);

/* ChaCha20-Poly1305 AEAD (RFC 8439) - MUST mirror Java ChaCha20 bit-exactly */
static uint32_t fnj_rotl(uint32_t x, int n) {
    return (x << n) | (x >> (32 - n));
}

static uint32_t fnj_le32(const uint8_t* p) {
    return ((uint32_t)p[0]) | ((uint32_t)p[1] << 8) |
           ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

static void fnj_put_le32(uint8_t* p, uint32_t v) {
    p[0] = (uint8_t)v;
    p[1] = (uint8_t)(v >> 8);
    p[2] = (uint8_t)(v >> 16);
    p[3] = (uint8_t)(v >> 24);
}

static void fnj_put_le64(uint8_t* p, uint64_t v) {
    fnj_put_le32(p, (uint32_t)v);
    fnj_put_le32(p + 4, (uint32_t)(v >> 32));
}

static void fnj_wipe(void* ptr, size_t len) {
    volatile uint8_t* p = (volatile uint8_t*)ptr;
    while (len--) *p++ = 0;
}

static void fnj_unmask_key(uint8_t out[32], const unsigned char masked[32], uint32_t mask) {
    int i;
    for (i = 0; i < 32; i++) {
        out[i] = (uint8_t)(masked[i] ^ ((mask >> ((i & 3) * 8)) & 0xFFu));
    }
}

static void fnj_quarter_round(uint32_t* s, int a, int b, int c, int d) {
    s[a] += s[b]; s[d] = fnj_rotl(s[d] ^ s[a], 16);
    s[c] += s[d]; s[b] = fnj_rotl(s[b] ^ s[c], 12);
    s[a] += s[b]; s[d] = fnj_rotl(s[d] ^ s[a], 8);
    s[c] += s[d]; s[b] = fnj_rotl(s[b] ^ s[c], 7);
}

static void fnj_chacha20_block(uint32_t* out, const uint32_t* in) {
    int i;
    for (i = 0; i < 16; i++) out[i] = in[i];
    for (i = 0; i < 10; i++) {
        fnj_quarter_round(out, 0, 4, 8, 12);
        fnj_quarter_round(out, 1, 5, 9, 13);
        fnj_quarter_round(out, 2, 6, 10, 14);
        fnj_quarter_round(out, 3, 7, 11, 15);
        fnj_quarter_round(out, 0, 5, 10, 15);
        fnj_quarter_round(out, 1, 6, 11, 12);
        fnj_quarter_round(out, 2, 7, 8, 13);
        fnj_quarter_round(out, 3, 4, 9, 14);
    }
    for (i = 0; i < 16; i++) out[i] += in[i];
}

static void fnj_chacha20_init(uint32_t state[16], const uint8_t key[32], const uint8_t nonce[12], uint32_t counter) {
    int i;
    state[0] = 0x61707865u; state[1] = 0x3320646eu; state[2] = 0x79622d32u; state[3] = 0x6b206574u;
    for (i = 0; i < 8; i++) state[4 + i] = fnj_le32(key + i * 4);
    state[12] = counter;
    for (i = 0; i < 3; i++) state[13 + i] = fnj_le32(nonce + i * 4);
}

static void fnj_chacha20(uint8_t* data, size_t len, const uint8_t key[32], const uint8_t nonce[12], uint32_t counter) {
    uint32_t state[16], block[16];
    uint8_t keystream[64];
    size_t pos = 0, i;
    int j;

    fnj_chacha20_init(state, key, nonce, counter);
    while (pos < len) {
        fnj_chacha20_block(block, state);
        for (j = 0; j < 16; j++) fnj_put_le32(keystream + j * 4, block[j]);
        size_t take = (len - pos < 64) ? (len - pos) : 64;
        for (i = 0; i < take; i++) data[pos + i] ^= keystream[i];
        pos += take;
        state[12]++;
    }
    fnj_wipe(state, sizeof(state));
    fnj_wipe(block, sizeof(block));
    fnj_wipe(keystream, sizeof(keystream));
}

static void fnj_poly1305_block(uint64_t h[5], const uint8_t m[16],
                               uint64_t r0, uint64_t r1, uint64_t r2, uint64_t r3, uint64_t r4,
                               uint64_t s1, uint64_t s2, uint64_t s3, uint64_t s4) {
    uint64_t h0 = h[0] + (uint64_t)(fnj_le32(m) & 0x03ffffffu);
    uint64_t h1 = h[1] + (uint64_t)((fnj_le32(m + 3) >> 2) & 0x03ffffffu);
    uint64_t h2 = h[2] + (uint64_t)((fnj_le32(m + 6) >> 4) & 0x03ffffffu);
    uint64_t h3 = h[3] + (uint64_t)((fnj_le32(m + 9) >> 6) & 0x03ffffffu);
    uint64_t h4 = h[4] + (uint64_t)((fnj_le32(m + 12) >> 8) & 0x00ffffffu) + ((uint64_t)1 << 24);

    uint64_t d0 = h0 * r0 + h1 * s4 + h2 * s3 + h3 * s2 + h4 * s1;
    uint64_t d1 = h0 * r1 + h1 * r0 + h2 * s4 + h3 * s3 + h4 * s2;
    uint64_t d2 = h0 * r2 + h1 * r1 + h2 * r0 + h3 * s4 + h4 * s3;
    uint64_t d3 = h0 * r3 + h1 * r2 + h2 * r1 + h3 * r0 + h4 * s4;
    uint64_t d4 = h0 * r4 + h1 * r3 + h2 * r2 + h3 * r1 + h4 * r0;

    uint64_t c;
    c = d0 >> 26; h0 = d0 & 0x3ffffffu; d1 += c;
    c = d1 >> 26; h1 = d1 & 0x3ffffffu; d2 += c;
    c = d2 >> 26; h2 = d2 & 0x3ffffffu; d3 += c;
    c = d3 >> 26; h3 = d3 & 0x3ffffffu; d4 += c;
    c = d4 >> 26; h4 = d4 & 0x3ffffffu; h0 += c * 5u;
    c = h0 >> 26; h0 &= 0x3ffffffu;     h1 += c;
    h[0] = h0; h[1] = h1; h[2] = h2; h[3] = h3; h[4] = h4;
}

static void fnj_poly1305_update_padded(uint64_t h[5], const uint8_t* data, size_t len,
                                       uint64_t r0, uint64_t r1, uint64_t r2, uint64_t r3, uint64_t r4,
                                       uint64_t s1, uint64_t s2, uint64_t s3, uint64_t s4) {
    size_t pos = 0;
    while (pos + 16 <= len) {
        fnj_poly1305_block(h, data + pos, r0, r1, r2, r3, r4, s1, s2, s3, s4);
        pos += 16;
    }
    if (pos < len) {
        uint8_t pad[16] = {0};
        memcpy(pad, data + pos, len - pos);
        fnj_poly1305_block(h, pad, r0, r1, r2, r3, r4, s1, s2, s3, s4);
    }
}

static void fnj_poly1305_aead_tag(uint8_t tag[16], const uint8_t otk[32],
                                  const uint8_t* aad, size_t aad_len,
                                  const uint8_t* ct, size_t ct_len) {
    uint32_t t0 = fnj_le32(otk), t1 = fnj_le32(otk + 4), t2 = fnj_le32(otk + 8), t3 = fnj_le32(otk + 12);
    uint64_t r0 = t0 & 0x03ffffffu;
    uint64_t r1 = ((t0 >> 26) | (t1 << 6)) & 0x03ffff03u;
    uint64_t r2 = ((t1 >> 20) | (t2 << 12)) & 0x03ffc0ffu;
    uint64_t r3 = ((t2 >> 14) | (t3 << 18)) & 0x03f03fffu;
    uint64_t r4 = (t3 >> 8) & 0x000fffffu;
    uint64_t s1 = r1 * 5u, s2 = r2 * 5u, s3 = r3 * 5u, s4 = r4 * 5u;
    uint64_t h[5] = {0, 0, 0, 0, 0};
    uint8_t lens[16];

    fnj_poly1305_update_padded(h, aad, aad_len, r0, r1, r2, r3, r4, s1, s2, s3, s4);
    fnj_poly1305_update_padded(h, ct, ct_len, r0, r1, r2, r3, r4, s1, s2, s3, s4);
    fnj_put_le64(lens, (uint64_t)aad_len);
    fnj_put_le64(lens + 8, (uint64_t)ct_len);
    fnj_poly1305_block(h, lens, r0, r1, r2, r3, r4, s1, s2, s3, s4);

    uint64_t h0 = h[0], h1 = h[1], h2 = h[2], h3 = h[3], h4 = h[4];
    uint64_t c;
    c = h1 >> 26; h1 &= 0x3ffffffu; h2 += c;
    c = h2 >> 26; h2 &= 0x3ffffffu; h3 += c;
    c = h3 >> 26; h3 &= 0x3ffffffu; h4 += c;
    c = h4 >> 26; h4 &= 0x3ffffffu; h0 += c * 5u;
    c = h0 >> 26; h0 &= 0x3ffffffu; h1 += c;

    uint64_t g0 = h0 + 5u; c = g0 >> 26; g0 &= 0x3ffffffu;
    uint64_t g1 = h1 + c;  c = g1 >> 26; g1 &= 0x3ffffffu;
    uint64_t g2 = h2 + c;  c = g2 >> 26; g2 &= 0x3ffffffu;
    uint64_t g3 = h3 + c;  c = g3 >> 26; g3 &= 0x3ffffffu;
    uint64_t g4 = h4 + c - ((uint64_t)1 << 26);

    uint64_t mask = (g4 >> 63) - 1u;
    h0 = (h0 & ~mask) | (g0 & mask);
    h1 = (h1 & ~mask) | (g1 & mask);
    h2 = (h2 & ~mask) | (g2 & mask);
    h3 = (h3 & ~mask) | (g3 & mask);
    h4 = (h4 & ~mask) | (g4 & mask);

    uint64_t w0 = (h0 | (h1 << 26)) & 0xffffffffu;
    uint64_t w1 = ((h1 >> 6) | (h2 << 20)) & 0xffffffffu;
    uint64_t w2 = ((h2 >> 12) | (h3 << 14)) & 0xffffffffu;
    uint64_t w3 = ((h3 >> 18) | (h4 << 8)) & 0xffffffffu;

    uint64_t f = w0 + fnj_le32(otk + 16); w0 = f & 0xffffffffu;
    f = w1 + fnj_le32(otk + 20) + (f >> 32); w1 = f & 0xffffffffu;
    f = w2 + fnj_le32(otk + 24) + (f >> 32); w2 = f & 0xffffffffu;
    f = w3 + fnj_le32(otk + 28) + (f >> 32); w3 = f & 0xffffffffu;

    fnj_put_le32(tag, (uint32_t)w0);
    fnj_put_le32(tag + 4, (uint32_t)w1);
    fnj_put_le32(tag + 8, (uint32_t)w2);
    fnj_put_le32(tag + 12, (uint32_t)w3);
}

static int fnj_aead_open(uint8_t* data, size_t len, const uint8_t* aad, size_t aad_len,
                         const uint8_t tag[16], const uint8_t key[32], const uint8_t nonce[12]) {
    uint32_t state[16], block[16];
    uint8_t otk[32], expected[16];
    volatile uint8_t diff = 0;
    int i;

    fnj_chacha20_init(state, key, nonce, 0u);
    fnj_chacha20_block(block, state);
    for (i = 0; i < 8; i++) fnj_put_le32(otk + i * 4, block[i]);
    fnj_poly1305_aead_tag(expected, otk, aad, aad_len, data, len);
    for (i = 0; i < 16; i++) diff |= (uint8_t)(expected[i] ^ tag[i]);

    fnj_wipe(state, sizeof(state));
    fnj_wipe(block, sizeof(block));
    fnj_wipe(otk, sizeof(otk));
    fnj_wipe(expected, sizeof(expected));
    if (diff != 0) return -1;

    fnj_chacha20(data, len, key, nonce, 1u);
    return 0;
}

const char* fnj_str_at(jint idx) {
    if (!g_strs || idx < 0 || idx >= fnj_str_count) return "";
    return g_strs[idx];
}

jint fnj_init(JNIEnv* env) {
    if (atomic_load_explicit(&g_inited, memory_order_acquire)) return 0;
    while (atomic_flag_test_and_set_explicit(&g_init_lock, memory_order_acquire)) { }
    if (atomic_load_explicit(&g_inited, memory_order_relaxed)) {
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return 0;
    }
    if (!env || fnj_blob_len < 4 || fnj_str_blob_len < 4 || fnj_str_count < 0
            || fnj_mref_count < 0 || fnj_fref_count < 0 || fnj_mdef_count < 0 || fnj_cls_count < 0) {
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return -2;
    }
    jint rc = -1;
    unsigned char* blob = (unsigned char*)malloc((size_t)fnj_blob_len);
    unsigned char* str_buf = (unsigned char*)malloc((size_t)fnj_str_blob_len);
    const char** strs = NULL;
#ifdef _WIN32
    int tlsAllocated = 0;
#endif
    if (!blob || !str_buf) {
        rc = -1;
        goto fail;
    }
    memcpy(blob, fnj_blob, (size_t)fnj_blob_len);
    memcpy(str_buf, fnj_str_blob, (size_t)fnj_str_blob_len);

    {
        uint8_t key[32];
        uint8_t aad[12];
        uint32_t mz = g_mba_zero;
        uint32_t magic_c = (0x434A4E46u ^ 0xA55A3C69u) ^ (mz + 0xA55A3C69u);
        uint32_t magic_s = (0x534A4E46u ^ 0x5AA5C396u) ^ (mz + 0x5AA5C396u);
        fnj_unmask_key(key, fnj_key, fnj_key_mask);
        fnj_put_le32(aad, magic_c);
        fnj_put_le32(aad + 4, (uint32_t)fnj_blob_len);
        fnj_put_le32(aad + 8, (uint32_t)fnj_mdef_count);
        int code_ok = fnj_aead_open(blob, (size_t)fnj_blob_len, aad, sizeof(aad), fnj_blob_tag, key, fnj_nonce);
        fnj_wipe(key, sizeof(key));
        if (code_ok != 0 || fnj_le32(blob) != magic_c) {
            rc = -2;
            goto fail;
        }

        fnj_unmask_key(key, fnj_str_key, fnj_str_key_mask);
        fnj_put_le32(aad, magic_s);
        fnj_put_le32(aad + 4, (uint32_t)fnj_str_blob_len);
        fnj_put_le32(aad + 8, (uint32_t)fnj_str_count);
        int str_ok = fnj_aead_open(str_buf, (size_t)fnj_str_blob_len, aad, sizeof(aad), fnj_str_tag, key, fnj_str_nonce);
        fnj_wipe(key, sizeof(key));
        if (str_ok != 0 || fnj_le32(str_buf) != magic_s) {
            rc = -2;
            goto fail;
        }
    }

    strs = (const char**)calloc((size_t)(fnj_str_count > 0 ? fnj_str_count : 1), sizeof(const char*));
    if (!strs) {
        rc = -3;
        goto fail;
    }
    {
        size_t pos = 4;
        jint idx;
        for (idx = 0; idx < fnj_str_count; idx++) {
            if (pos >= (size_t)fnj_str_blob_len) { rc = -2; goto fail; }
            strs[idx] = (const char*)(str_buf + pos);
            while (pos < (size_t)fnj_str_blob_len && str_buf[pos] != 0) pos++;
            if (pos >= (size_t)fnj_str_blob_len) { rc = -2; goto fail; }
            pos++;
        }
        if (pos != (size_t)fnj_str_blob_len) { rc = -2; goto fail; }
    }

    g_code = blob; blob = NULL;
    g_str_buf = str_buf; str_buf = NULL;
    g_strs = strs; strs = NULL;
    g_classes = calloc((size_t)(fnj_str_count > 0 ? fnj_str_count : 1), sizeof(*g_classes));
    g_mids = calloc((size_t)(fnj_mref_count > 0 ? fnj_mref_count : 1), sizeof(*g_mids));
    g_fids = calloc((size_t)(fnj_fref_count > 0 ? fnj_fref_count : 1), sizeof(*g_fids));
    g_strings = calloc((size_t)(fnj_str_count > 0 ? fnj_str_count : 1), sizeof(*g_strings));
    if (!g_classes || !g_mids || !g_fids || !g_strings) {
        rc = -3;
        goto fail;
    }
    { jint i;
      for (i=0; i<fnj_str_count; i++) { atomic_init(&g_classes[i], NULL); atomic_init(&g_strings[i], NULL); }
      for (i=0; i<fnj_mref_count; i++) atomic_init(&g_mids[i], NULL);
      for (i=0; i<fnj_fref_count; i++) atomic_init(&g_fids[i], NULL); }
    { jclass local = (*env)->FindClass(env, "[Z");
      if (!local) (*env)->ExceptionClear(env);
      else { g_boolArray = (*env)->NewGlobalRef(env, local); (*env)->DeleteLocalRef(env, local); } }
    { jclass local = (*env)->FindClass(env, "java/lang/reflect/Array");
      if (!local) (*env)->ExceptionClear(env);
      else {
          g_reflectArray = (*env)->NewGlobalRef(env, local);
          (*env)->DeleteLocalRef(env, local);
          if (g_reflectArray) {
              g_multiNew = (*env)->GetStaticMethodID(env, g_reflectArray, "newInstance",
                      "(Ljava/lang/Class;[I)Ljava/lang/Object;");
              if (!g_multiNew) (*env)->ExceptionClear(env);
          }
      } }
    { jclass local = (*env)->FindClass(env, "java/lang/Class");
      if (!local) (*env)->ExceptionClear(env);
      else {
          g_classClass = (*env)->NewGlobalRef(env, local);
          (*env)->DeleteLocalRef(env, local);
          if (g_classClass) {
              g_getComponentType = (*env)->GetMethodID(env, g_classClass, "getComponentType",
                      "()Ljava/lang/Class;");
              if (!g_getComponentType) (*env)->ExceptionClear(env);
              g_getClassLoader = (*env)->GetMethodID(env, g_classClass, "getClassLoader",
                      "()Ljava/lang/ClassLoader;");
              if (!g_getClassLoader) (*env)->ExceptionClear(env);
              g_forName3 = (*env)->GetStaticMethodID(env, g_classClass, "forName",
                      "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;");
              if (!g_forName3) (*env)->ExceptionClear(env);
              g_getName = (*env)->GetMethodID(env, g_classClass, "getName",
                      "()Ljava/lang/String;");
              if (!g_getName) (*env)->ExceptionClear(env);
              g_getModifiers = (*env)->GetMethodID(env, g_classClass, "getModifiers",
                      "()I");
              if (!g_getModifiers) (*env)->ExceptionClear(env);
          }
      } }
    if (!g_boolArray || !g_reflectArray || !g_multiNew || !g_classClass
            || !g_getComponentType || !g_getClassLoader || !g_forName3
            || !g_getName || !g_getModifiers) {
        rc = -4;
        goto fail;
    }
    fnj_jtbl_init(env);
    g_mba_zero = 0u;
#ifdef _WIN32
    if (atomic_load_explicit(&g_ctx_tls, memory_order_acquire) == FNJ_TLS_INVALID) {
        unsigned long tlsIdx = TlsAlloc();
        if (tlsIdx == FNJ_TLS_INVALID) {
            rc = -4;
            goto fail;
        }
        atomic_store_explicit(&g_ctx_tls, tlsIdx, memory_order_release);
        tlsAllocated = 1;
    }
#endif
    {
        uint32_t af = fnj_detect_agents();
        atomic_store_explicit(&g_agent_flags, af, memory_order_relaxed);
        atomic_store_explicit(&g_integrity_token, fnj_compute_integrity_token(af), memory_order_release);
    }
    if (fnj_nvm_count < 0 || fnj_nvm_blob_len < 0) {
        rc = -5;
        goto fail;
    }
    if (fnj_nvm_count > 0 || fnj_nvm_blob_len > 0) {
        if (fnj_nvm_blob_len < 16) {
            rc = -5;
            goto fail;
        }
        unsigned char* vm_plain = (unsigned char*)malloc((size_t)fnj_nvm_blob_len);
        if (!vm_plain) {
            rc = -5;
            goto fail;
        }
        memcpy(vm_plain, fnj_nvm_blob, (size_t)fnj_nvm_blob_len);
        uint8_t vkey[32];
        uint8_t vaad[12];
        uint32_t mz = g_mba_zero;
        uint32_t magic_v = (0x564A4E46u ^ 0x3C69A55Au) ^ (mz + 0x3C69A55Au);
        fnj_unmask_key(vkey, fnj_nvm_key, fnj_nvm_key_mask);
        fnj_put_le32(vaad, magic_v);
        fnj_put_le32(vaad + 4, (uint32_t)fnj_nvm_blob_len);
        fnj_put_le32(vaad + 8, (uint32_t)fnj_nvm_count);
        int vm_ok = fnj_aead_open(vm_plain, (size_t)fnj_nvm_blob_len, vaad, sizeof(vaad), fnj_nvm_tag, vkey, fnj_nvm_nonce);
        fnj_wipe(vkey, sizeof(vkey));
        int load_ok = (vm_ok == 0) ? fnj_nvm_load_buffer(vm_plain, fnj_nvm_blob_len, fnj_nvm_count) : -1;
        fnj_wipe(vm_plain, (size_t)fnj_nvm_blob_len);
        free(vm_plain);
        if (vm_ok != 0 || load_ok != 0) {
            rc = -5;
            goto fail;
        }
    }
    atomic_store_explicit(&g_inited, 1, memory_order_release);
    atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
    return 0;

fail:
    fnj_nvm_dispose();
#ifdef _WIN32
    if (tlsAllocated) {
        unsigned long tlsIdx = atomic_exchange(&g_ctx_tls, FNJ_TLS_INVALID);
        if (tlsIdx != FNJ_TLS_INVALID) TlsFree(tlsIdx);
    }
#endif
    if (env) {
        if (g_boolArray) (*env)->DeleteGlobalRef(env, g_boolArray);
        if (g_reflectArray) (*env)->DeleteGlobalRef(env, g_reflectArray);
        if (g_classClass) (*env)->DeleteGlobalRef(env, g_classClass);
    }
    g_boolArray = NULL; g_reflectArray = NULL; g_classClass = NULL;
    g_multiNew = NULL; g_getComponentType = NULL; g_getClassLoader = NULL;
    g_forName3 = NULL; g_getName = NULL; g_getModifiers = NULL;
    atomic_store_explicit(&g_jtbl_ready, 0, memory_order_release);
    atomic_store_explicit(&g_jmask, 0u, memory_order_relaxed);
    for (int ji = 0; ji < FNJ_J_COUNT; ji++) atomic_store_explicit(&g_jtbl[ji], 0u, memory_order_relaxed);
    atomic_store_explicit(&g_agent_flags, 0u, memory_order_relaxed);
    atomic_store_explicit(&g_integrity_token, 0ULL, memory_order_release);
    free(g_classes); free(g_mids); free(g_fids); free(g_strings);
    g_classes = NULL; g_mids = NULL; g_fids = NULL; g_strings = NULL;
    free(strs); free(g_strs); g_strs = NULL;
    if (str_buf) { fnj_wipe(str_buf, (size_t)fnj_str_blob_len); free(str_buf); }
    if (g_str_buf) { fnj_wipe(g_str_buf, (size_t)fnj_str_blob_len); free(g_str_buf); g_str_buf = NULL; }
    if (blob) { fnj_wipe(blob, (size_t)fnj_blob_len); free(blob); }
    if (g_code) { fnj_wipe(g_code, (size_t)fnj_blob_len); free(g_code); g_code = NULL; }
    atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
    return rc;
}

void fnj_bind_owner_class(JNIEnv* env, jclass cls) {
    if (!env || !cls || !g_classClass || !g_getClassLoader) return;
    if (atomic_load_explicit(&g_owner_loader, memory_order_acquire) != NULL) return;
    jobject loader = (*env)->CallObjectMethod(env, cls, g_getClassLoader);
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionClear(env); return; }
    if (!loader) return;
    jobject weak = (*env)->NewWeakGlobalRef(env, loader);
    (*env)->DeleteLocalRef(env, loader);
    if (!weak) return;
    jobject expected = NULL;
    if (!atomic_compare_exchange_strong(&g_owner_loader, &expected, weak)) {
        (*env)->DeleteWeakGlobalRef(env, weak);
    }
}

jint fnj_register_natives(JNIEnv* env, jclass cls, const JNINativeMethod* methods, jint n) {
    typedef jint (JNICALL *fn_t)(JNIEnv*, jclass, const JNINativeMethod*, jint);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_REGISTER_NATIVES);
    return fn ? fn(env, cls, methods, n) : (*env)->RegisterNatives(env, cls, methods, n);
}

void fnj_register_target(JNIEnv* env, jclass target, const jint* nameIdxs, const fnj_reg_fn* regFns, jint count) {
    if (!env || !target) return;
    if (!atomic_load_explicit(&g_inited, memory_order_acquire) || !g_classClass || !g_getName) {
        fnj_throw_by_name(env, "java/lang/UnsatisfiedLinkError", "lira native runtime not initialized");
        return;
    }
    fnj_bind_owner_class(env, target);
    jstring nm = (jstring)(*env)->CallObjectMethod(env, target, g_getName);
    if ((*env)->ExceptionCheck(env) || !nm) {
        if (nm) (*env)->DeleteLocalRef(env, nm);
        return;
    }
    const char* u = (*env)->GetStringUTFChars(env, nm, NULL);
    if (!u) {
        (*env)->DeleteLocalRef(env, nm);
        return;
    }
    jint found = -1;
    for (jint i = 0; i < count; i++) {
        const char* expected = fnj_str_at(nameIdxs[i]);
        jint k = 0;
        while (u[k] && expected[k] && (u[k] == '.' ? '/' : u[k]) == expected[k]) k++;
        if (!u[k] && !expected[k]) { found = i; break; }
    }
    (*env)->ReleaseStringUTFChars(env, nm, u);
    (*env)->DeleteLocalRef(env, nm);
    /* found < 0 is intentionally a no-op because JarRewriter.forceClinitPrefix invokes
       NativeLoader.registerNatives0(CodePool.class) for classes with 0 native methods
       solely to force native library initialization before VM runtime calls. */
    if (found >= 0 && regFns[found] != NULL) {
        if (regFns[found](env, target) != 0 && !(*env)->ExceptionCheck(env)) {
            fnj_throw_by_name(env, "java/lang/UnsatisfiedLinkError", "RegisterNatives failed");
        }
    }
}

/* Resolve+cache a class by StrTab index. On failure the JNI exception is left PENDING. */
jclass fnj_class(JNIEnv* env, jint strIdx) {
    jclass c;
    if (strIdx < 0 || strIdx >= fnj_str_count) {
        /* Callers treat NULL as "exception pending" and goto dispatch. Returning NULL with
           nothing pending made dispatch fall through to uncaught and report res.threw=1 with
           no exception, which violates the JNI contract the Java stub relies on. */
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: class index out of range");
        return NULL;
    }
    fnj_context* ctx = fnj_get_ctx();
    if (ctx && !ctx->classes) {
        ctx->classes = calloc((size_t)fnj_str_count, sizeof(jclass));
        if (!ctx->classes) { fnj_throw_by_name(env,"java/lang/OutOfMemoryError","fnj class roots"); return NULL; }
    }
    if (ctx && ctx->classes[strIdx]) return ctx->classes[strIdx];
    jclass oldWeak = atomic_load(&g_classes[strIdx]);
    if (oldWeak) {
        c = (*env)->NewLocalRef(env, oldWeak);
        if (c) { if (ctx) ctx->classes[strIdx]=c; return c; }
        if ((*env)->ExceptionCheck(env)) return NULL;
    }
    {
        static const char* prims[9] = {"int","void","long","double","float","boolean","byte","char","short"};
        static const char* boxes[9] = {"java/lang/Integer","java/lang/Void","java/lang/Long","java/lang/Double",
            "java/lang/Float","java/lang/Boolean","java/lang/Byte","java/lang/Character","java/lang/Short"};
        const char* n = g_strs[strIdx];
        int bi = -1, i;
        for (i = 0; i < 9; i++) if (!strcmp(n, prims[i])) { bi = i; break; }
        if (bi >= 0) {
            jclass box = (*env)->FindClass(env, boxes[bi]);
            jfieldID tid;
            if (!box) return NULL;
            tid = (*env)->GetStaticFieldID(env, box, "TYPE", "Ljava/lang/Class;");
            if (!tid) { (*env)->DeleteLocalRef(env, box); return NULL; }
            c = (jclass)(*env)->GetStaticObjectField(env, box, tid);
            (*env)->DeleteLocalRef(env, box);
            if (!c) return NULL;
        } else {
            typedef jclass (JNICALL *fc_t)(JNIEnv*, const char*);
            fc_t fc = (fc_t)fnj_jfn(FNJ_J_FIND_CLASS);
            c = fc ? fc(env, n) : (*env)->FindClass(env, n);
            if (!c) {
                /* Owner-ClassLoader fallback for custom/isolated loaders without pinning the loader.
                   Only fallback on class-not-found / NoClassDefFoundError, never on ExceptionInInitializerError. */
                jobject ownerWeak = atomic_load_explicit(&g_owner_loader, memory_order_acquire);
                if (ownerWeak && g_classClass && g_forName3) {
                    jthrowable origEx = (*env)->ExceptionOccurred(env);
                    (*env)->ExceptionClear(env);
                    int tryFallback = 0;
                    if (origEx) {
                        jclass ncdfe = (*env)->FindClass(env, "java/lang/NoClassDefFoundError");
                        if (ncdfe) {
                            if ((*env)->IsInstanceOf(env, origEx, ncdfe)) tryFallback = 1;
                            (*env)->DeleteLocalRef(env, ncdfe);
                        } else {
                            (*env)->ExceptionClear(env);
                        }
                    }
                    if (tryFallback) {
                        jobject loader = (*env)->NewLocalRef(env, ownerWeak);
                        if (loader) {
                            size_t nlen = strlen(n);
                            char* dotted = (char*)malloc(nlen + 1);
                            if (dotted) {
                                memcpy(dotted, n, nlen + 1);
                                for (size_t di = 0; di < nlen; di++) if (dotted[di] == '/') dotted[di] = '.';
                                jstring jname = (*env)->NewStringUTF(env, dotted);
                                free(dotted);
                                if (jname) {
                                    c = (jclass)(*env)->CallStaticObjectMethod(env, g_classClass, g_forName3, jname, JNI_FALSE, loader);
                                    (*env)->DeleteLocalRef(env, jname);
                                    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionClear(env); c = NULL; }
                                }
                            }
                            (*env)->DeleteLocalRef(env, loader);
                        }
                    }
                    if (!c && origEx) {
                        (*env)->Throw(env, origEx);
                        (*env)->DeleteLocalRef(env, origEx);
                        return NULL;
                    }
                    if (origEx) (*env)->DeleteLocalRef(env, origEx);
                }
                if (!c) return NULL;
            }
        }
    }
    {
        jclass weak = (jclass)(*env)->NewWeakGlobalRef(env, c), expected = oldWeak;
        if (!weak) return NULL;
        if (atomic_compare_exchange_strong(&g_classes[strIdx], &expected, weak)) {
            if (oldWeak) {
                fnj_retired_weak* node = (fnj_retired_weak*)malloc(sizeof(fnj_retired_weak));
                if (node) {
                    node->weak = oldWeak;
                    while (atomic_flag_test_and_set_explicit(&g_retired_lock, memory_order_acquire)) { }
                    node->next = g_retired_weaks;
                    g_retired_weaks = node;
                    atomic_flag_clear_explicit(&g_retired_lock, memory_order_release);
                }
            }
        } else {
            (*env)->DeleteWeakGlobalRef(env, weak);
        }
    }
    if (ctx) ctx->classes[strIdx]=c;
    return c;
}

void fnj_dispose(JNIEnv* env) {
    jint i;
    while (atomic_flag_test_and_set_explicit(&g_init_lock, memory_order_acquire)) { }
    atomic_store_explicit(&g_inited, 0, memory_order_release);
    atomic_store_explicit(&g_jtbl_ready, 0, memory_order_release);
    atomic_store_explicit(&g_jmask, 0u, memory_order_relaxed);
    for (i = 0; i < FNJ_J_COUNT; i++) atomic_store_explicit(&g_jtbl[i], 0u, memory_order_relaxed);
    atomic_store_explicit(&g_agent_flags, 0u, memory_order_relaxed);
    atomic_store_explicit(&g_integrity_token, 0ULL, memory_order_release);
    if (env && g_classes) for (i=0;i<fnj_str_count;i++) {
        jclass c=atomic_load(&g_classes[i]); if(c)(*env)->DeleteWeakGlobalRef(env,c);
    }
    {
        while (atomic_flag_test_and_set_explicit(&g_retired_lock, memory_order_acquire)) { }
        fnj_retired_weak* node = g_retired_weaks;
        g_retired_weaks = NULL;
        atomic_flag_clear_explicit(&g_retired_lock, memory_order_release);
        while (node) {
            fnj_retired_weak* next = node->next;
            if (env && node->weak) (*env)->DeleteWeakGlobalRef(env, node->weak);
            free(node);
            node = next;
        }
    }
    if (env && g_strings) for (i=0;i<fnj_str_count;i++) {
        jstring s=atomic_load(&g_strings[i]); if(s)(*env)->DeleteGlobalRef(env,s);
    }
    if (env) {
        if(g_boolArray)(*env)->DeleteGlobalRef(env,g_boolArray);
        if(g_reflectArray)(*env)->DeleteGlobalRef(env,g_reflectArray);
        if(g_classClass)(*env)->DeleteGlobalRef(env,g_classClass);
        { jobject ow = atomic_exchange(&g_owner_loader, NULL); if (ow) (*env)->DeleteWeakGlobalRef(env, ow); }
    } else {
        atomic_store_explicit(&g_owner_loader, NULL, memory_order_release);
    }
#ifdef _WIN32
    { unsigned long tlsIdx = atomic_exchange(&g_ctx_tls, FNJ_TLS_INVALID);
      if (tlsIdx != FNJ_TLS_INVALID) TlsFree(tlsIdx); }
#endif
    fnj_nvm_dispose();
    if (g_str_buf && fnj_str_blob_len > 0) fnj_wipe(g_str_buf, (size_t)fnj_str_blob_len);
    if (g_code && fnj_blob_len > 0) fnj_wipe(g_code, (size_t)fnj_blob_len);
    free(g_classes); free(g_strings); free(g_mids); free(g_fids); free(g_strs); free(g_str_buf); free(g_code);
    g_classes=NULL; g_strings=NULL; g_mids=NULL; g_fids=NULL; g_strs=NULL; g_str_buf=NULL; g_code=NULL;
    g_boolArray=NULL; g_reflectArray=NULL; g_classClass=NULL; g_multiNew=NULL; g_getComponentType=NULL;
    g_getClassLoader=NULL; g_forName3=NULL; g_getName=NULL; g_getModifiers=NULL;
    atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
}

/* Catch type resolution is passive. FindClass would initialize a nonmatching catch
   class. Resolve using the declaring caller's loader without initializing the type. */
static jclass fnj_catch_class(JNIEnv* env, jint strIdx, jint callerIdx) {
    if (!g_strs || strIdx < 0 || strIdx >= fnj_str_count || callerIdx < 0 || callerIdx >= fnj_str_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: catch class index out of range");
        return NULL;
    }
    if (!g_classClass || !g_getClassLoader || !g_forName3) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: Class reflection unavailable");
        return NULL;
    }
    jclass owner=fnj_class(env,callerIdx), result=NULL;
    jobject loader=NULL; jstring name=NULL; char* dotted=NULL;
    if(!owner)return NULL;
    loader=(*env)->CallObjectMethod(env,owner,g_getClassLoader);
    if((*env)->ExceptionCheck(env))goto cleanup;
    dotted=malloc(strlen(g_strs[strIdx])+1);
    if(!dotted) { fnj_throw_by_name(env,"java/lang/OutOfMemoryError","fnj catch type"); goto cleanup; }
    strcpy(dotted,g_strs[strIdx]);
    for(char* p=dotted;*p;p++)if(*p=='/')*p='.';
    name=(*env)->NewStringUTF(env,dotted); if(!name)goto cleanup;
    result=(jclass)(*env)->CallStaticObjectMethod(env,g_classClass,g_forName3,name,JNI_FALSE,loader);
    if((*env)->ExceptionCheck(env))result=NULL;
cleanup:
    free(dotted); if(name)(*env)->DeleteLocalRef(env,name); if(loader)(*env)->DeleteLocalRef(env,loader);
    if(!fnj_get_ctx() && owner)(*env)->DeleteLocalRef(env,owner);
    return result;
}

/* ---------------- helpers ---------------- */

static jmethodID fnj_mid(JNIEnv* env, jint slot, const fnj_mref* r, jclass owner, jint wantStatic) {
    jmethodID m = atomic_load(&g_mids[slot]);
    if (m) return m;
    if (!g_strs || r->nameStr < 0 || r->nameStr >= fnj_str_count || r->descStr < 0 || r->descStr >= fnj_str_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: method ref string out of range");
        return NULL;
    }
    m = wantStatic ? (*env)->GetStaticMethodID(env, owner, g_strs[r->nameStr], g_strs[r->descStr])
                   : (*env)->GetMethodID(env, owner, g_strs[r->nameStr], g_strs[r->descStr]);
    if (!m) return NULL;
    { jmethodID expected = NULL; if (!atomic_compare_exchange_strong(&g_mids[slot], &expected, m)) m = expected; }
    return m;
}

static jfieldID fnj_fid(JNIEnv* env, jint slot, const fnj_fref* r, jclass owner, jint wantStatic) {
    jfieldID f = atomic_load(&g_fids[slot]);
    if (f) return f;
    if (!g_strs || r->nameStr < 0 || r->nameStr >= fnj_str_count || r->descStr < 0 || r->descStr >= fnj_str_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: field ref string out of range");
        return NULL;
    }
    f = wantStatic ? (*env)->GetStaticFieldID(env, owner, g_strs[r->nameStr], g_strs[r->descStr])
                   : (*env)->GetFieldID(env, owner, g_strs[r->nameStr], g_strs[r->descStr]);
    if (!f) return NULL;
    { jfieldID expected = NULL; if (!atomic_compare_exchange_strong(&g_fids[slot], &expected, f)) f = expected; }
    return f;
}

static jstring fnj_str_obj(JNIEnv* env, jint slot) {
    if (!g_strings || !g_strs || slot < 0 || slot >= fnj_str_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: string index out of range");
        return NULL;
    }
    jstring s = atomic_load(&g_strings[slot]);
    if (s) return s;
    jstring literal = (*env)->NewStringUTF(env, g_strs[slot]);
    if (!literal) return NULL;
    jclass type = (*env)->GetObjectClass(env, literal);
    jmethodID intern = type ? (*env)->GetMethodID(env, type, "intern", "()Ljava/lang/String;") : NULL;
    if (type) (*env)->DeleteLocalRef(env, type);
    jstring canonical = intern ? (*env)->CallObjectMethodA(env, literal, intern, NULL) : NULL;
    s = (!(*env)->ExceptionCheck(env) && canonical) ? (*env)->NewGlobalRef(env, canonical) : NULL;
    if (canonical && canonical != literal) (*env)->DeleteLocalRef(env, canonical);
    (*env)->DeleteLocalRef(env, literal);
    if (!s) return NULL;
    { jstring expected = NULL;
      if (!atomic_compare_exchange_strong(&g_strings[slot], &expected, s)) {
          (*env)->DeleteGlobalRef(env, s); s = expected;
      } }
    return s;
}

static void fnj_throw_by_name(JNIEnv* env, const char* cls, const char* msg) {
    jclass c = (*env)->FindClass(env, cls);
    if (c) { (*env)->ThrowNew(env, c, msg); (*env)->DeleteLocalRef(env, c); }
}

static jint fnj_find_handler(JNIEnv* env, const fnj_mdef* md, jint pc, jobject t) {
    jint k;
    for (k = 0; k < md->excCount; k++) {
        const fnj_exc* e = &fnj_excs[md->excOff + k];
        if (pc >= e->start && pc < e->end) {
            if (e->catchStr < 0) return e->handler;
            {
                jclass cc = fnj_catch_class(env, e->catchStr, md->clsStr);
                if (!cc) return -2;
                jint matches=(*env)->IsInstanceOf(env, t, cc);
                (*env)->DeleteLocalRef(env,cc);
                if (matches) return e->handler;
            }
        }
    }
    return -1;
}

static jint g4s(const unsigned char* d, int p) {
    return (jint)(((uint32_t)d[p] << 24) | ((uint32_t)d[p + 1] << 16) | ((uint32_t)d[p + 2] << 8) | (uint32_t)d[p + 3]);
}

static jint fnj_ishr(jint value, jint shift) {
    uint32_t bits = (uint32_t)value;
    shift &= 31;
    return (jint)(shift == 0 ? bits : (bits >> shift) | ((value < 0 ? UINT32_MAX : 0) << (32 - shift)));
}
static jlong fnj_lshr(jlong value, jint shift) {
    uint64_t bits = (uint64_t)value;
    shift &= 63;
    return (jlong)(shift == 0 ? bits : (bits >> shift) | ((value < 0 ? UINT64_MAX : 0) << (64 - shift)));
}

/* JVM f2i/f2l/d2i/d2l: NaN->0, clamp, truncate toward zero */
static jint fnj_d2i(jdouble v) {
    if (v != v) return 0;
    if (v >= 2147483647.0) return 2147483647;
    if (v <= -2147483648.0) return (-2147483647 - 1);
    return (jint)v;
}
static jlong fnj_d2l(jdouble v) {
    if (v != v) return 0;
    if (v >= 9223372036854775807.0) return 9223372036854775807LL;
    if (v <= -9223372036854775808.0) return (-9223372036854775807LL - 1);
    return (jlong)v;
}
static jint fnj_f2i(jfloat v) { return fnj_d2i((jdouble)v); }
static jlong fnj_f2l(jfloat v) { return fnj_d2l((jdouble)v); }

static jint fnj_idiv(jint a, jint b) { if (b == -1) return (jint)(-(jlong)a); return a / b; }
static jint fnj_irem(jint a, jint b) { if (b == -1) return 0; return a % b; }
static jlong fnj_ldiv(jlong a, jlong b) {
    if (a == INT64_MIN && b == -1) return a;
    return a / b;
}
static jlong fnj_lrem(jlong a, jlong b) { if (b == -1) return 0; return a % b; }

/* pop method args (right-to-left) honoring slot widths; returns count */
/* cap is the declared length of `out`. The bound is checked during the descriptor walk,
   before anything is popped, so *sp is untouched on failure. Returns -1 with an InternalError
   pending if the descriptor needs more slots than the caller can hold. */
static jint fnj_pop_args(JNIEnv* env, const char* desc, jint* sp, fnj_slot* st, jvalue* out, jint cap) {
    jint kinds[FNJ_MAX_ARGS], n = 0, i;
    const char* d = desc + 1;
    if (cap > FNJ_MAX_ARGS) cap = FNJ_MAX_ARGS;
    while (*d != ')' && *d) {
        char c = *d;
        if (n >= cap) {
            fnj_throw_by_name(env, "java/lang/InternalError", "fnj: too many call arguments");
            return -1;
        }
        if (c == 'J') { kinds[n++] = 6; d++; }
        else if (c == 'D') { kinds[n++] = 8; d++; }
        else if (c == 'F') { kinds[n++] = 7; d++; }
        else if (c == 'Z') { kinds[n++] = 1; d++; }
        else if (c == 'B') { kinds[n++] = 2; d++; }
        else if (c == 'C') { kinds[n++] = 3; d++; }
        else if (c == 'S') { kinds[n++] = 4; d++; }
        else if (c == 'L') { kinds[n++] = 9; while (*d && *d != ';') d++; if (*d) d++; }
        else if (c == '[') { kinds[n++] = 9; while (*d == '[') d++; if (*d == 'L') { while (*d && *d != ';') d++; if (*d) d++; } else d++; }
        else { kinds[n++] = 5; d++; }
    }
    for (i = n - 1; i >= 0; i--) {
        switch (kinds[i]) {
            case 1: out[i].z = (jboolean)(st[--(*sp)].i & 1); break;
            case 2: out[i].b = (jbyte)st[--(*sp)].i; break;
            case 3: out[i].c = (jchar)st[--(*sp)].i; break;
            case 4: out[i].s = (jshort)st[--(*sp)].i; break;
            case 6: *sp -= 2; out[i].j = st[*sp].j; break;
            case 8: *sp -= 2; out[i].d = st[*sp].d; break;
            case 7: out[i].f = st[--(*sp)].f; break;
            case 9: out[i].l = st[--(*sp)].l; break;
            default: out[i].i = st[--(*sp)].i; break;
        }
    }
    return n;
}

/* mode: 0 virtual, 1 nonvirtual(special), 2 static */
static fnj_slot fnj_call(JNIEnv* env, jint mslot, jobject self, jclass owner, jint mode, jvalue* args) {
    fnj_slot r; r.j = 0;
    if (!g_mids || mslot < 0 || mslot >= fnj_mref_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: method ref out of range");
        return r;
    }
    const fnj_mref* mr = &fnj_mrefs[mslot];
    int freeOwner = 0;
    if (!owner) { owner = fnj_class(env, mr->clsStr); if (!owner) return r; freeOwner = (fnj_get_ctx() == NULL); }
    jmethodID mid = fnj_mid(env, mslot, mr, owner, mode == 2);
    if (!mid) { if (freeOwner) (*env)->DeleteLocalRef(env, owner); return r; }
    if (mode == 0) {
        switch (mr->kind) {
        case 9: r.l = (*env)->CallObjectMethodA(env, self, mid, args); break;
        case 1: r.i = (*env)->CallBooleanMethodA(env, self, mid, args); break;
        case 2: r.i = (*env)->CallByteMethodA(env, self, mid, args); break;
        case 3: r.i = (*env)->CallCharMethodA(env, self, mid, args); break;
        case 4: r.i = (*env)->CallShortMethodA(env, self, mid, args); break;
        case 5: r.i = (*env)->CallIntMethodA(env, self, mid, args); break;
        case 6: r.j = (*env)->CallLongMethodA(env, self, mid, args); break;
        case 7: r.f = (*env)->CallFloatMethodA(env, self, mid, args); break;
        case 8: r.d = (*env)->CallDoubleMethodA(env, self, mid, args); break;
        default: (*env)->CallVoidMethodA(env, self, mid, args); break;
        }
    } else if (mode == 1) {
        switch (mr->kind) {
        case 9: r.l = (*env)->CallNonvirtualObjectMethodA(env, self, owner, mid, args); break;
        case 1: r.i = (*env)->CallNonvirtualBooleanMethodA(env, self, owner, mid, args); break;
        case 2: r.i = (*env)->CallNonvirtualByteMethodA(env, self, owner, mid, args); break;
        case 3: r.i = (*env)->CallNonvirtualCharMethodA(env, self, owner, mid, args); break;
        case 4: r.i = (*env)->CallNonvirtualShortMethodA(env, self, owner, mid, args); break;
        case 5: r.i = (*env)->CallNonvirtualIntMethodA(env, self, owner, mid, args); break;
        case 6: r.j = (*env)->CallNonvirtualLongMethodA(env, self, owner, mid, args); break;
        case 7: r.f = (*env)->CallNonvirtualFloatMethodA(env, self, owner, mid, args); break;
        case 8: r.d = (*env)->CallNonvirtualDoubleMethodA(env, self, owner, mid, args); break;
        default: (*env)->CallNonvirtualVoidMethodA(env, self, owner, mid, args); break;
        }
    } else {
        switch (mr->kind) {
        case 9: r.l = (*env)->CallStaticObjectMethodA(env, owner, mid, args); break;
        case 1: r.i = (*env)->CallStaticBooleanMethodA(env, owner, mid, args); break;
        case 2: r.i = (*env)->CallStaticByteMethodA(env, owner, mid, args); break;
        case 3: r.i = (*env)->CallStaticCharMethodA(env, owner, mid, args); break;
        case 4: r.i = (*env)->CallStaticShortMethodA(env, owner, mid, args); break;
        case 5: r.i = (*env)->CallStaticIntMethodA(env, owner, mid, args); break;
        case 6: r.j = (*env)->CallStaticLongMethodA(env, owner, mid, args); break;
        case 7: r.f = (*env)->CallStaticFloatMethodA(env, owner, mid, args); break;
        case 8: r.d = (*env)->CallStaticDoubleMethodA(env, owner, mid, args); break;
        default: (*env)->CallStaticVoidMethodA(env, owner, mid, args); break;
        }
    }
    if (freeOwner) (*env)->DeleteLocalRef(env, owner);
    return r;
}

static fnj_slot fnj_get_field(JNIEnv* env, jint slot, jobject obj, jint isStatic) {
    fnj_slot r; r.j = 0;
    if (!g_fids || slot < 0 || slot >= fnj_fref_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: field ref out of range");
        return r;
    }
    const fnj_fref* fr = &fnj_frefs[slot];
    jclass owner = fnj_class(env, fr->clsStr);
    jfieldID fid;
    if (!owner) return r;
    fid = fnj_fid(env, slot, fr, owner, isStatic);
    if (!fid) { if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, owner); return r; }
    if (isStatic) {
        switch (fr->kind) {
        case 9: r.l = (*env)->GetStaticObjectField(env, owner, fid); break;
        case 1: r.i = (*env)->GetStaticBooleanField(env, owner, fid); break;
        case 2: r.i = (*env)->GetStaticByteField(env, owner, fid); break;
        case 3: r.i = (*env)->GetStaticCharField(env, owner, fid); break;
        case 4: r.i = (*env)->GetStaticShortField(env, owner, fid); break;
        case 5: r.i = (*env)->GetStaticIntField(env, owner, fid); break;
        case 6: r.j = (*env)->GetStaticLongField(env, owner, fid); break;
        case 7: r.f = (*env)->GetStaticFloatField(env, owner, fid); break;
        case 8: r.d = (*env)->GetStaticDoubleField(env, owner, fid); break;
        default: break;
        }
    } else {
        switch (fr->kind) {
        case 9: r.l = (*env)->GetObjectField(env, obj, fid); break;
        case 1: r.i = (*env)->GetBooleanField(env, obj, fid); break;
        case 2: r.i = (*env)->GetByteField(env, obj, fid); break;
        case 3: r.i = (*env)->GetCharField(env, obj, fid); break;
        case 4: r.i = (*env)->GetShortField(env, obj, fid); break;
        case 5: r.i = (*env)->GetIntField(env, obj, fid); break;
        case 6: r.j = (*env)->GetLongField(env, obj, fid); break;
        case 7: r.f = (*env)->GetFloatField(env, obj, fid); break;
        case 8: r.d = (*env)->GetDoubleField(env, obj, fid); break;
        default: break;
        }
    }
    if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, owner);
    return r;
}

static void fnj_put_field(JNIEnv* env, jint slot, jobject obj, jint isStatic, fnj_slot v) {
    if (!g_fids || slot < 0 || slot >= fnj_fref_count) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: field ref out of range");
        return;
    }
    const fnj_fref* fr = &fnj_frefs[slot];
    jclass owner = fnj_class(env, fr->clsStr);
    jfieldID fid;
    if (!owner) return;
    fid = fnj_fid(env, slot, fr, owner, isStatic);
    if (!fid) { if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, owner); return; }
    if (isStatic) {
        switch (fr->kind) {
        case 9: (*env)->SetStaticObjectField(env, owner, fid, v.l); break;
        case 1: (*env)->SetStaticBooleanField(env, owner, fid, (jboolean)(v.i & 1)); break;
        case 2: (*env)->SetStaticByteField(env, owner, fid, (jbyte)v.i); break;
        case 3: (*env)->SetStaticCharField(env, owner, fid, (jchar)v.i); break;
        case 4: (*env)->SetStaticShortField(env, owner, fid, (jshort)v.i); break;
        case 5: (*env)->SetStaticIntField(env, owner, fid, v.i); break;
        case 6: (*env)->SetStaticLongField(env, owner, fid, v.j); break;
        case 7: (*env)->SetStaticFloatField(env, owner, fid, v.f); break;
        case 8: (*env)->SetStaticDoubleField(env, owner, fid, v.d); break;
        default: break;
        }
    } else {
        switch (fr->kind) {
        case 9: (*env)->SetObjectField(env, obj, fid, v.l); break;
        case 1: (*env)->SetBooleanField(env, obj, fid, (jboolean)(v.i & 1)); break;
        case 2: (*env)->SetByteField(env, obj, fid, (jbyte)v.i); break;
        case 3: (*env)->SetCharField(env, obj, fid, (jchar)v.i); break;
        case 4: (*env)->SetShortField(env, obj, fid, (jshort)v.i); break;
        case 5: (*env)->SetIntField(env, obj, fid, v.i); break;
        case 6: (*env)->SetLongField(env, obj, fid, v.j); break;
        case 7: (*env)->SetFloatField(env, obj, fid, v.f); break;
        case 8: (*env)->SetDoubleField(env, obj, fid, v.d); break;
        default: break;
        }
    }
    if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, owner);
}

/* push a value produced by invoke/getfield, honoring its slot width */
#define FNJ_PUSH_BY_KIND(slotv, kind) do { if ((kind) == 9) FNJ_OWN((slotv).l); st[sp] = (slotv); sp += ((kind) == 6 || (kind) == 8) ? 2 : 1; } while (0)

/* ---------------- interpreter ---------------- */

#define FNJ_MAX_SLOTS 256

/* Own only local handles produced in this invocation. Parameters are borrowed and class /
   string caches are global. Scan raw slot bytes conservatively: a primitive or a dead local
   can retain a handle, but at most one per slot. Never compare Java object identity here:
   aliases can be different JNI handles, and each owned handle must stay alive until its last
   stack/local alias disappears. Sweeping only between bytecodes keeps temporary JNI args,
   return values and exception dispatch roots alive through callbacks and handlers. */
#define FNJ_REF_LIMIT (FNJ_MAX_SLOTS * 3)
#define FNJ_OWN(ref) do { jobject own__ = (ref); if (own__) refs[refCount++] = own__; } while (0)
static jint fnj_sweep(JNIEnv* env, jobject* refs, jint count,
                      fnj_slot* stack, jint sp, fnj_slot* locals, jint nlocals) {
    jint i, j, kept = 0;
    for (i = 0; i < count; i++) {
        int live = 0;
        for (j = 0; j < sp && !live; j++) live = !memcmp(&stack[j], &refs[i], sizeof(jobject));
        for (j = 0; j < nlocals && !live; j++) live = !memcmp(&locals[j], &refs[i], sizeof(jobject));
        if (live) refs[kept++] = refs[i];
        else (*env)->DeleteLocalRef(env, refs[i]);
    }
    return kept;
}

/* Check for a pending exception from the preceding JNI call and dispatch it. */
#define FNJ_EXC_AT() do { \
    if ((*env)->ExceptionCheck(env)) { \
        jobject t__ = (*env)->ExceptionOccurred(env); \
        (*env)->ExceptionClear(env); \
        FNJ_OWN(t__); \
        { jint h__ = fnj_find_handler(env, md, pcOp, t__); \
          if (h__ >= 0) { sp = 0; st[sp++].l = t__; pc = h__; goto next; } \
          if (h__ == -2) goto uncaught; } \
        (*env)->Throw(env, t__); \
        goto uncaught; \
    } } while (0)

/* Throw now (thrower sets the pending exception) and dispatch. */
#define FNJ_THROW_DISPATCH(thrower) do { thrower; goto dispatch; } while (0)

#define FNJ_NULL_CHECK(objv) do { if (!(objv)) { FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/NullPointerException", NULL)); } } while (0)

fnj_result fnj_exec(JNIEnv* env, jint defIdx, jobject self, jvalue* argv) {
    fnj_result res; res.v.j = 0; res.threw = 0;
    if (!atomic_load_explicit(&g_inited, memory_order_acquire)) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: runtime not initialized");
        res.threw = 1; return res;
    }
    if (defIdx < 0 || defIdx >= fnj_mdef_count || !g_code || !g_strs) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: method def out of range");
        res.threw = 1; return res;
    }
    const fnj_mdef* md = &fnj_mdefs[defIdx];
    /* BytecodeGuard verifies these bounds again after NativeSemantics lowering.
       Validate before allocating, including for a damaged native metadata table.
       Tiny VM stubs/getters must not pay for 512 slots at every recursive entry. */
    if (md->maxStack < 0 || md->maxStack > FNJ_MAX_SLOTS ||
        md->maxLocals < 0 || md->maxLocals > FNJ_MAX_SLOTS) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: invalid frame limits");
        res.threw = 1; return res;
    }
    if (md->descStr < 0 || md->descStr >= fnj_str_count || md->codeOff < 0 || md->codeLen < 0
            || (fnj_blob_len > 0 && (md->codeOff > fnj_blob_len || md->codeLen > fnj_blob_len - md->codeOff))) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: invalid method metadata");
        res.threw = 1; return res;
    }
    const unsigned char* code = g_code + md->codeOff;
    const jint* remap = fnj_remaps + md->remapBase;
    jint stackSlots = md->maxStack ? md->maxStack : 1;
    jint localSlots = md->maxLocals ? md->maxLocals : 1;
    fnj_slot st[stackSlots], va[localSlots];
    memset(st, 0, sizeof(st)); memset(va, 0, sizeof(va));
    jobject refs[FNJ_REF_LIMIT + 2];
    jint refCount = 0;
    jint sp = 0, pc = 0, pcOp = 0;
    jlong lw;

    /* place arguments into locals */
    {
        jint vi = 0, ai = 0;
        const char* d = g_strs[md->descStr] + 1;
        if (!md->isStatic) va[vi++].l = self;
        while (*d != ')' && *d) {
            char c = *d;
            if (c == 'J') { va[vi].j = argv[ai++].j; vi += 2; d++; }
            else if (c == 'D') { va[vi].d = argv[ai++].d; vi += 2; d++; }
            else if (c == 'F') { va[vi++].f = argv[ai++].f; d++; }
            else if (c == 'L') { va[vi++].l = argv[ai++].l; while (*d && *d != ';') d++; if (*d) d++; }
            else if (c == '[') { va[vi++].l = argv[ai++].l; while (*d == '[') d++; if (*d == 'L') { while (*d && *d != ';') d++; if (*d) d++; } else d++; }
            else { va[vi++].i = argv[ai++].i; d++; }
        }
    }

    if ((*env)->PushLocalFrame(env, 1024) != 0) { res.threw = 1; return res; }
    fnj_context context = { fnj_get_ctx(), NULL }; fnj_set_ctx(&context);

    for (;;) {
        jint v, w, r;
        jint off;
        fnj_slot a;
        if (refCount >= FNJ_REF_LIMIT)
            refCount = fnj_sweep(env, refs, refCount, st, sp, va, md->maxLocals);
        pcOp = pc;
        {
            unsigned int op = code[pc++];
            switch (op) {

            /* 0x00-0x0F constants */
            case 0x00: break;
            case 0x01: st[sp++].l = NULL; break;
            case 0x02: case 0x03: case 0x04: case 0x05: case 0x06: case 0x07: case 0x08:
                st[sp++].i = (jint)op - 3; break;
            case 0x09: case 0x0A: st[sp].j = (jlong)(op - 0x09); sp += 2; break;
            case 0x0B: case 0x0C: case 0x0D: st[sp++].f = (jfloat)(op - 0x0B); break;
            case 0x0E: case 0x0F: st[sp].d = (jdouble)(op - 0x0E); sp += 2; break;
            /* 0x10-0x14 */
            case 0x10: st[sp++].i = (jint)(signed char)code[pc]; pc++; break;
            case 0x11: st[sp++].i = (jint)(int16_t)((code[pc] << 8) | code[pc + 1]); pc += 2; break;
            case 0x12: case 0x13: {
                jint cpi = (op == 0x12) ? code[pc] : ((code[pc] << 8) | code[pc + 1]);
                pc += (op == 0x12) ? 1 : 2;
                r = remap[cpi];
                switch (((uint32_t)r) >> 28) {
                case 1: st[sp++].i = fnj_ints[r & 0x0FFFFFFF]; break;
                case 3: st[sp++].f = fnj_floats[r & 0x0FFFFFFF]; break;
                case 5: st[sp++].l = fnj_str_obj(env, r & 0x0FFFFFFF); FNJ_EXC_AT(); break;
                case 6: st[sp++].l = fnj_class(env, fnj_clss[r & 0x0FFFFFFF]); FNJ_EXC_AT(); break;
                default: goto bad_stream;
                }
                break;
            }
            case 0x14: {
                jint cpi = (code[pc] << 8) | code[pc + 1]; pc += 2;
                r = remap[cpi];
                switch (((uint32_t)r) >> 28) {
                case 2: st[sp].j = fnj_longs[r & 0x0FFFFFFF]; sp += 2; break;
                case 4: st[sp].d = fnj_doubles[r & 0x0FFFFFFF]; sp += 2; break;
                default: goto bad_stream;
                }
                break;
            }
            /* 0x15-0x19 _load with index */
            case 0x15: st[sp++].i = va[code[pc]].i; pc++; break;
            case 0x16: st[sp].j = va[code[pc]].j; sp += 2; pc++; break;
            case 0x17: st[sp++].f = va[code[pc]].f; pc++; break;
            case 0x18: st[sp].d = va[code[pc]].d; sp += 2; pc++; break;
            case 0x19: st[sp++].l = va[code[pc]].l; pc++; break;
            /* 0x1A-0x2D loads */
            case 0x1A: case 0x1B: case 0x1C: case 0x1D: st[sp++].i = va[op - 0x1A].i; break;
            case 0x1E: case 0x1F: case 0x20: case 0x21: st[sp].j = va[op - 0x1E].j; sp += 2; break;
            case 0x22: case 0x23: case 0x24: case 0x25: st[sp++].f = va[op - 0x22].f; break;
            case 0x26: case 0x27: case 0x28: case 0x29: st[sp].d = va[op - 0x26].d; sp += 2; break;
            case 0x2A: case 0x2B: case 0x2C: case 0x2D: st[sp++].l = va[op - 0x2A].l; break;
            /* 0x2E-0x35 array loads */
            case 0x2E: case 0x2F: case 0x30: case 0x31: case 0x32: case 0x33: case 0x34: case 0x35: {
                jint idx = st[--sp].i;
                jobject arr = st[--sp].l;
                jint n;
                FNJ_NULL_CHECK(arr);
                n = (*env)->GetArrayLength(env, arr);
                if (idx < 0 || idx >= n) {
                    FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArrayIndexOutOfBoundsException", NULL));
                }
                switch (op) {
                case 0x2E: { jint t; (*env)->GetIntArrayRegion(env, arr, idx, 1, &t); st[sp++].i = t; } break;
                case 0x2F: { jlong t; (*env)->GetLongArrayRegion(env, arr, idx, 1, &t); st[sp].j = t; sp += 2; } break;
                case 0x30: { jfloat t; (*env)->GetFloatArrayRegion(env, arr, idx, 1, &t); st[sp++].f = t; } break;
                case 0x31: { jdouble t; (*env)->GetDoubleArrayRegion(env, arr, idx, 1, &t); st[sp].d = t; sp += 2; } break;
                case 0x32: st[sp++].l = (*env)->GetObjectArrayElement(env, arr, idx); FNJ_OWN(st[sp - 1].l); break;
                case 0x33:
                    if ((*env)->IsInstanceOf(env, arr, g_boolArray)) { jboolean t; (*env)->GetBooleanArrayRegion(env, arr, idx, 1, &t); st[sp++].i = t; }
                    else { jbyte t; (*env)->GetByteArrayRegion(env, arr, idx, 1, &t); st[sp++].i = t; }
                    break;
                case 0x34: { jchar t; (*env)->GetCharArrayRegion(env, arr, idx, 1, &t); st[sp++].i = t; } break;
                case 0x35: { jshort t; (*env)->GetShortArrayRegion(env, arr, idx, 1, &t); st[sp++].i = t; } break;
                }
                if (op == 0x32) FNJ_EXC_AT();
                break;
            }
            /* 0x36-0x3A _store with index */
            case 0x36: va[code[pc]].i = st[--sp].i; pc++; break;
            case 0x37: sp -= 2; va[code[pc]].j = st[sp].j; pc++; break;
            case 0x38: va[code[pc]].f = st[--sp].f; pc++; break;
            case 0x39: sp -= 2; va[code[pc]].d = st[sp].d; pc++; break;
            case 0x3A: va[code[pc]].l = st[--sp].l; pc++; break;
            /* 0x3B-0x4E stores */
            case 0x3B: case 0x3C: case 0x3D: case 0x3E: va[op - 0x3B].i = st[--sp].i; break;
            case 0x3F: case 0x40: case 0x41: case 0x42: sp -= 2; va[op - 0x3F].j = st[sp].j; break;
            case 0x43: case 0x44: case 0x45: case 0x46: va[op - 0x43].f = st[--sp].f; break;
            case 0x47: case 0x48: case 0x49: case 0x4A: sp -= 2; va[op - 0x47].d = st[sp].d; break;
            case 0x4B: case 0x4C: case 0x4D: case 0x4E: va[op - 0x4B].l = st[--sp].l; break;
            /* 0x4F-0x56 array stores */
            case 0x4F: case 0x50: case 0x51: case 0x52: case 0x53: case 0x54: case 0x55: case 0x56: {
                fnj_slot val;
                jint idx;
                jobject arr;
                jint n;
                if (op == 0x50 || op == 0x52) { sp -= 2; val = st[sp]; }
                else val = st[--sp];
                idx = st[--sp].i;
                arr = st[--sp].l;
                FNJ_NULL_CHECK(arr);
                n = (*env)->GetArrayLength(env, arr);
                if (idx < 0 || idx >= n) {
                    FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArrayIndexOutOfBoundsException", NULL));
                }
                switch (op) {
                case 0x4F: (*env)->SetIntArrayRegion(env, arr, idx, 1, &val.i); break;
                case 0x50: (*env)->SetLongArrayRegion(env, arr, idx, 1, &val.j); break;
                case 0x51: (*env)->SetFloatArrayRegion(env, arr, idx, 1, &val.f); break;
                case 0x52: (*env)->SetDoubleArrayRegion(env, arr, idx, 1, &val.d); break;
                case 0x53: (*env)->SetObjectArrayElement(env, arr, idx, val.l); break;
                case 0x54:
                    if ((*env)->IsInstanceOf(env, arr, g_boolArray)) { jboolean q = (jboolean)(val.i & 1); (*env)->SetBooleanArrayRegion(env, arr, idx, 1, &q); }
                    else { jbyte q = (jbyte)val.i; (*env)->SetByteArrayRegion(env, arr, idx, 1, &q); }
                    break;
                case 0x55: { jchar q = (jchar)val.i; (*env)->SetCharArrayRegion(env, arr, idx, 1, &q); } break;
                case 0x56: { jshort q = (jshort)val.i; (*env)->SetShortArrayRegion(env, arr, idx, 1, &q); } break;
                }
                if (op == 0x53) FNJ_EXC_AT();
                break;
            }
            /* 0x57-0x5F stack ops */
            case 0x57: sp--; break;
            case 0x58: sp -= 2; break;
            case 0x59: st[sp] = st[sp - 1]; sp++; break;
            case 0x5A: st[sp] = st[sp - 1]; st[sp - 1] = st[sp - 2]; st[sp - 2] = st[sp]; sp++; break;
            case 0x5B: st[sp] = st[sp - 1]; st[sp - 1] = st[sp - 2]; st[sp - 2] = st[sp - 3]; st[sp - 3] = st[sp]; sp++; break;
            case 0x5C: st[sp] = st[sp - 2]; st[sp + 1] = st[sp - 1]; sp += 2; break;
            case 0x5D: { fnj_slot v1 = st[sp - 1], v2 = st[sp - 2], v3 = st[sp - 3];
                         st[sp - 3] = v2; st[sp - 2] = v1; st[sp - 1] = v3; st[sp] = v2; st[sp + 1] = v1; sp += 2; } break;
            case 0x5E: { fnj_slot v1 = st[sp - 1], v2 = st[sp - 2], v3 = st[sp - 3], v4 = st[sp - 4];
                         st[sp - 4] = v2; st[sp - 3] = v1; st[sp - 2] = v4; st[sp - 1] = v3; st[sp] = v2; st[sp + 1] = v1; sp += 2; } break;
            case 0x5F: a = st[sp - 1]; st[sp - 1] = st[sp - 2]; st[sp - 2] = a; break;
            /* int arithmetic */
            case 0x60: st[sp - 2].i = (jint)((uint32_t)st[sp - 2].i + (uint32_t)st[sp - 1].i); sp--; break;
            case 0x64: st[sp - 2].i = (jint)((uint32_t)st[sp - 2].i - (uint32_t)st[sp - 1].i); sp--; break;
            case 0x68: st[sp - 2].i = (jint)((uint32_t)st[sp - 2].i * (uint32_t)st[sp - 1].i); sp--; break;
            case 0x6C: w = st[--sp].i; v = st[sp - 1].i;
                if (w == 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArithmeticException", "/ by zero"));
                st[sp - 1].i = fnj_idiv(v, w); break;
            case 0x70: w = st[--sp].i; v = st[sp - 1].i;
                if (w == 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArithmeticException", "/ by zero"));
                st[sp - 1].i = fnj_irem(v, w); break;
            case 0x74: st[sp - 1].i = (jint)(0 - (uint32_t)st[sp - 1].i); break;
            /* shifts: 0x78 ishl, 0x79 lshl, 0x7a ishr, 0x7b lshr, 0x7c iushr, 0x7d lushr */
            case 0x78: w = st[--sp].i; st[sp - 1].i = (jint)((uint32_t)st[sp - 1].i << (w & 31)); break;
            case 0x79: w = st[--sp].i; st[sp - 2].j = (jlong)((uint64_t)st[sp - 2].j << (w & 63)); break;
            case 0x7A: w = st[--sp].i; st[sp - 1].i = fnj_ishr(st[sp - 1].i, w); break;
            /* logicals: 0x7e iand, 0x7f land, 0x80 ior, 0x81 lor, 0x82 ixor, 0x83 lxor */
            case 0x7E: st[sp - 2].i &= st[sp - 1].i; sp--; break;
            case 0x7F: st[sp - 4].j &= st[sp - 2].j; sp -= 2; break;
            case 0x80: st[sp - 2].i |= st[sp - 1].i; sp--; break;
            case 0x81: st[sp - 4].j |= st[sp - 2].j; sp -= 2; break;
            case 0x82: st[sp - 2].i ^= st[sp - 1].i; sp--; break;
            case 0x83: st[sp - 4].j ^= st[sp - 2].j; sp -= 2; break;
            /* long arithmetic (shift counts are ints) */
            case 0x61: st[sp - 4].j = (jlong)((uint64_t)st[sp - 4].j + (uint64_t)st[sp - 2].j); sp -= 2; break;
            case 0x65: st[sp - 4].j = (jlong)((uint64_t)st[sp - 4].j - (uint64_t)st[sp - 2].j); sp -= 2; break;
            case 0x69: st[sp - 4].j = (jlong)((uint64_t)st[sp - 4].j * (uint64_t)st[sp - 2].j); sp -= 2; break;
            case 0x6D: lw = st[sp - 2].j;
                if (lw == 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArithmeticException", "/ by zero"));
                st[sp - 4].j = fnj_ldiv(st[sp - 4].j, lw); sp -= 2; break;
            case 0x71: lw = st[sp - 2].j;
                if (lw == 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ArithmeticException", "/ by zero"));
                st[sp - 4].j = fnj_lrem(st[sp - 4].j, lw); sp -= 2; break;
            case 0x75: st[sp - 2].j = (jlong)(0 - (uint64_t)st[sp - 2].j); break;
            case 0x7B: w = st[--sp].i; st[sp - 2].j = fnj_lshr(st[sp - 2].j, w); break;
            case 0x7C: w = st[--sp].i; st[sp - 1].i = (jint)((uint32_t)st[sp - 1].i >> (w & 31)); break;
            case 0x7D: w = st[--sp].i; st[sp - 2].j = (jlong)((uint64_t)st[sp - 2].j >> (w & 63)); break;
            /* float arithmetic */
            case 0x62: st[sp - 2].f += st[sp - 1].f; sp--; break;
            case 0x66: st[sp - 2].f -= st[sp - 1].f; sp--; break;
            case 0x6A: st[sp - 2].f *= st[sp - 1].f; sp--; break;
            case 0x6E: st[sp - 2].f /= st[sp - 1].f; sp--; break;
            case 0x72: st[sp - 2].f = (jfloat)fmod((double)st[sp - 2].f, (double)st[sp - 1].f); sp--; break;
            case 0x76: st[sp - 1].f = -st[sp - 1].f; break;
            /* double arithmetic */
            case 0x63: st[sp - 4].d += st[sp - 2].d; sp -= 2; break;
            case 0x67: st[sp - 4].d -= st[sp - 2].d; sp -= 2; break;
            case 0x6B: st[sp - 4].d *= st[sp - 2].d; sp -= 2; break;
            case 0x6F: st[sp - 4].d /= st[sp - 2].d; sp -= 2; break;
            case 0x73: st[sp - 4].d = fmod(st[sp - 4].d, st[sp - 2].d); sp -= 2; break;
            case 0x77: st[sp - 2].d = -st[sp - 2].d; break;
            /* 0x84 iinc */
            case 0x84: v = code[pc]; w = (jint)(signed char)code[pc + 1]; va[v].i = (jint)((uint32_t)va[v].i + (uint32_t)w); pc += 2; break;
            /* 0x85-0x93 conversions */
            case 0x85: { jlong t = (jlong)st[sp - 1].i; sp--; st[sp].j = t; sp += 2; } break;         /* i2l */
            case 0x86: st[sp - 1].f = (jfloat)st[sp - 1].i; break;                                    /* i2f */
            case 0x87: { jdouble t = (jdouble)st[sp - 1].i; sp--; st[sp].d = t; sp += 2; } break;     /* i2d */
            case 0x88: { jlong t; sp -= 2; t = st[sp].j; st[sp].i = (jint)t; sp += 1; } break;        /* l2i */
            case 0x89: { jfloat t = (jfloat)st[sp - 2].j; sp -= 2; st[sp++].f = t; } break;           /* l2f */
            case 0x8A: { jdouble t = (jdouble)st[sp - 2].j; sp -= 2; st[sp].d = t; sp += 2; } break;  /* l2d */
            case 0x8B: st[sp - 1].i = fnj_f2i(st[sp - 1].f); break;                                   /* f2i */
            case 0x8C: { jlong t = fnj_f2l(st[sp - 1].f); st[sp - 1].j = t; sp += 1; } break;         /* f2l */
            case 0x8D: { jdouble t = (jdouble)st[sp - 1].f; st[sp - 1].d = t; sp += 1; } break;       /* f2d */
            case 0x8E: { jdouble t; sp -= 2; t = st[sp].d; st[sp].i = fnj_d2i(t); sp += 1; } break;   /* d2i */
            case 0x8F: { jdouble t; sp -= 2; t = st[sp].d; st[sp].j = fnj_d2l(t); sp += 2; } break;   /* d2l */
            case 0x90: { jfloat t = (jfloat)st[sp - 2].d; sp -= 2; st[sp++].f = t; } break;           /* d2f */
            case 0x91: st[sp - 1].i = (jint)(signed char)st[sp - 1].i; break;                          /* i2b */
            case 0x92: st[sp - 1].i = (jint)(jchar)st[sp - 1].i; break;                                /* i2c */
            case 0x93: st[sp - 1].i = (jint)(int16_t)st[sp - 1].i; break;                              /* i2s */
            /* 0x94-0x98 comparisons */
            case 0x94: { jlong b; sp -= 2; b = st[sp].j; sp -= 2; { jlong x = st[sp].j; st[sp].i = (x > b) - (x < b); } sp += 1; } break; /* lcmp */
            case 0x95: case 0x96: { jfloat b = st[--sp].f; jfloat x = st[--sp].f;
                st[sp++].i = (x != x || b != b) ? ((op == 0x95) ? -1 : 1) : ((x > b) - (x < b)); } break;
            case 0x97: case 0x98: { jdouble b; sp -= 2; b = st[sp].d; sp -= 2; { jdouble x = st[sp].d;
                st[sp].i = (x != x || b != b) ? ((op == 0x97) ? -1 : 1) : ((x > b) - (x < b)); } sp += 1; } break;
            /* 0x99-0x9E if<cond> */
            case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E: {
                v = st[--sp].i;
                off = (int16_t)((code[pc] << 8) | code[pc + 1]);
                if ((op == 0x99 && v == 0) || (op == 0x9A && v != 0) || (op == 0x9B && v < 0) ||
                    (op == 0x9C && v >= 0) || (op == 0x9D && v > 0) || (op == 0x9E && v <= 0))
                    pc = pcOp + off; else pc += 2;
                break;
            }
            /* 0x9F-0xA6 icmp/acmp */
            case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4: {
                w = st[--sp].i; v = st[--sp].i;
                off = (int16_t)((code[pc] << 8) | code[pc + 1]);
                if ((op == 0x9F && v == w) || (op == 0xA0 && v != w) || (op == 0xA1 && v < w) ||
                    (op == 0xA2 && v >= w) || (op == 0xA3 && v > w) || (op == 0xA4 && v <= w))
                    pc = pcOp + off; else pc += 2;
                break;
            }
            case 0xA5: case 0xA6: {
                jobject y = st[--sp].l, x = st[--sp].l;
                off = (int16_t)((code[pc] << 8) | code[pc + 1]);
                if (op == 0xA5 ? (*env)->IsSameObject(env, x, y) : !(*env)->IsSameObject(env, x, y)) pc = pcOp + off; else pc += 2;
                break;
            }
            /* 0xA7 goto */
            case 0xA7: off = (int16_t)((code[pc] << 8) | code[pc + 1]); pc = pcOp + off; break;
            /* 0xAA tableswitch */
            case 0xAA: {
                jint p = (pcOp + 4) & ~3;
                jint dflt = g4s(code, p);
                jint lo = g4s(code, p + 4), hi = g4s(code, p + 8);
                v = st[--sp].i;
                if (v < lo || v > hi) pc = pcOp + dflt;
                else pc = pcOp + g4s(code, p + 12 + (v - lo) * 4);
                break;
            }
            /* 0xAB lookupswitch */
            case 0xAB: {
                jint p = (pcOp + 4) & ~3;
                jint dflt = g4s(code, p);
                jint np = g4s(code, p + 4);
                jint lo = 0, hi = np - 1;
                v = st[--sp].i;
                pc = pcOp + dflt;
                while (lo <= hi) {
                    jint mid = lo + ((hi - lo) >> 1);
                    jint key = g4s(code, p + 8 + mid * 8);
                    if (key == v) { pc = pcOp + g4s(code, p + 12 + mid * 8); break; }
                    if (key < v) lo = mid + 1; else hi = mid - 1;
                }
                break;
            }
            /* 0xAC-0xB1 returns */
            case 0xAC: res.v.i = st[--sp].i; goto done;
            case 0xAD: sp -= 2; res.v.j = st[sp].j; goto done;
            case 0xAE: res.v.f = st[--sp].f; goto done;
            case 0xAF: sp -= 2; res.v.d = st[sp].d; goto done;
            case 0xB0: res.v.l = st[--sp].l; goto done_obj;
            case 0xB1: goto done;
            /* 0xB2-0xB5 fields */
            case 0xB2: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         a = fnj_get_field(env, r & 0x0FFFFFFF, NULL, 1); FNJ_EXC_AT();
                         FNJ_PUSH_BY_KIND(a, fnj_frefs[r & 0x0FFFFFFF].kind); } break;
            case 0xB3: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jint k = fnj_frefs[r & 0x0FFFFFFF].kind;
                           if (k == 6 || k == 8) { sp -= 2; a = st[sp]; } else a = st[--sp]; }
                         fnj_put_field(env, r & 0x0FFFFFFF, NULL, 1, a); FNJ_EXC_AT(); } break;
            case 0xB4: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jobject o = st[--sp].l; FNJ_NULL_CHECK(o);
                           a = fnj_get_field(env, r & 0x0FFFFFFF, o, 0); FNJ_EXC_AT();
                           FNJ_PUSH_BY_KIND(a, fnj_frefs[r & 0x0FFFFFFF].kind); } } break;
            case 0xB5: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jint k = fnj_frefs[r & 0x0FFFFFFF].kind;
                           if (k == 6 || k == 8) { sp -= 2; a = st[sp]; } else a = st[--sp];
                           { jobject o = st[--sp].l; FNJ_NULL_CHECK(o);
                             fnj_put_field(env, r & 0x0FFFFFFF, o, 0, a); } } FNJ_EXC_AT(); } break;
            /* 0xB6/0xB9 invokevirtual/interface */
            case 0xB6: case 0xB9: {
                r = remap[(code[pc] << 8) | code[pc + 1]];
                pc += (op == 0xB9) ? 4 : 2;
                { jvalue args[FNJ_MAX_ARGS]; jobject selfv;
                  if (fnj_pop_args(env, g_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
                  selfv = st[--sp].l; FNJ_NULL_CHECK(selfv);
                  a = fnj_call(env, r & 0x0FFFFFFF, selfv, NULL, 0, args); FNJ_EXC_AT();
                  if (fnj_mrefs[r & 0x0FFFFFFF].kind != 0) FNJ_PUSH_BY_KIND(a, fnj_mrefs[r & 0x0FFFFFFF].kind); }
                break;
            }
            /* 0xB7 invokespecial */
            case 0xB7: {
                r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                { jvalue args[FNJ_MAX_ARGS]; jobject selfv;
                  if (fnj_pop_args(env, g_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
                  selfv = st[--sp].l;
                  { jclass owner = fnj_class(env, fnj_mrefs[r & 0x0FFFFFFF].clsStr);
                    if (!owner) goto dispatch;
                    /* Resolution happens before the null check, matching the JVM. A null
                       receiver used to skip the call silently instead of throwing. */
                    FNJ_NULL_CHECK(selfv);
                    a = fnj_call(env, r & 0x0FFFFFFF, selfv, owner, 1, args); FNJ_EXC_AT();
                    if (fnj_mrefs[r & 0x0FFFFFFF].kind != 0) FNJ_PUSH_BY_KIND(a, fnj_mrefs[r & 0x0FFFFFFF].kind);
                    } }
                break;
            }
            /* 0xB8 invokestatic */
            case 0xB8: {
                r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                { jvalue args[FNJ_MAX_ARGS];
                  if (fnj_pop_args(env, g_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
                  { jclass owner = fnj_class(env, fnj_mrefs[r & 0x0FFFFFFF].clsStr);
                    if (!owner) goto dispatch;
                    a = fnj_call(env, r & 0x0FFFFFFF, NULL, owner, 2, args); FNJ_EXC_AT();
                    if (fnj_mrefs[r & 0x0FFFFFFF].kind != 0) FNJ_PUSH_BY_KIND(a, fnj_mrefs[r & 0x0FFFFFFF].kind); } }
                break;
            }
            /* 0xBB new */
            case 0xBB: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jclass owner = fnj_catch_class(env, fnj_clss[r & 0x0FFFFFFF], md->clsStr);
                           if (!owner) goto dispatch;
                           FNJ_OWN(owner);
                           jmethodID modifiers = g_getModifiers ? g_getModifiers : (*env)->GetMethodID(env, g_classClass, "getModifiers", "()I");
                           if(!modifiers)goto dispatch;
                           jint flags=(*env)->CallIntMethod(env,owner,modifiers); FNJ_EXC_AT();
                           if(flags & 0x600) FNJ_THROW_DISPATCH(fnj_throw_by_name(env,"java/lang/InstantiationError",NULL));
                           a.l = (*env)->AllocObject(env, owner); FNJ_EXC_AT(); FNJ_OWN(a.l); st[sp++] = a; } } break;
            /* 0xBC newarray */
            case 0xBC: { jint at = code[pc]; pc += 1; v = st[--sp].i;
                         if (v < 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/NegativeArraySizeException", NULL));
                         switch (at) {
                         case 4: a.l = (*env)->NewBooleanArray(env, v); break;
                         case 5: a.l = (*env)->NewCharArray(env, v); break;
                         case 6: a.l = (*env)->NewFloatArray(env, v); break;
                         case 7: a.l = (*env)->NewDoubleArray(env, v); break;
                         case 8: a.l = (*env)->NewByteArray(env, v); break;
                         case 9: a.l = (*env)->NewShortArray(env, v); break;
                         case 10: a.l = (*env)->NewIntArray(env, v); break;
                         case 11: a.l = (*env)->NewLongArray(env, v); break;
                         default: goto bad_stream;
                         }
                         FNJ_EXC_AT(); FNJ_OWN(a.l); st[sp++] = a; } break;
            /* 0xBD anewarray */
            case 0xBD: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2; v = st[--sp].i;
                         if (v < 0) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/NegativeArraySizeException", NULL));
                         { jclass comp = fnj_class(env, fnj_clss[r & 0x0FFFFFFF]);
                           if (!comp) goto dispatch;
                           a.l = (*env)->NewObjectArray(env, v, comp, NULL); FNJ_EXC_AT(); FNJ_OWN(a.l); st[sp++] = a; } } break;
            /* 0xBE arraylength */
            case 0xBE: FNJ_NULL_CHECK(st[sp - 1].l); st[sp - 1].i = (*env)->GetArrayLength(env, st[sp - 1].l); break;
            /* 0xBF athrow */
            case 0xBF: { jobject t = st[--sp].l;
                         if (!t) FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/NullPointerException", NULL));
                         (*env)->Throw(env, t); goto dispatch; }
            /* 0xC0 checkcast */
            case 0xC0: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jobject o = st[sp - 1].l;
                           if (o) { jclass cc = fnj_class(env, fnj_clss[r & 0x0FFFFFFF]);
                                    if (!cc) goto dispatch;
                                    if (!(*env)->IsInstanceOf(env, o, cc)) {
                                        FNJ_THROW_DISPATCH(fnj_throw_by_name(env, "java/lang/ClassCastException", NULL));
                                    } } } } break;
            /* 0xC1 instanceof */
            case 0xC1: { r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                         { jobject o = st[--sp].l;
                           if (!o) st[sp++].i = 0;
                           else { jclass cc = fnj_class(env, fnj_clss[r & 0x0FFFFFFF]);
                                  if (!cc) goto dispatch;
                                  st[sp++].i = (*env)->IsInstanceOf(env, o, cc) ? 1 : 0; } } } break;
            /* 0xC2/0xC3 monitors */
            case 0xC2: { jobject o = st[--sp].l; FNJ_NULL_CHECK(o);
                         (*env)->MonitorEnter(env, o); FNJ_EXC_AT(); } break;
            case 0xC3: { jobject o = st[--sp].l; FNJ_NULL_CHECK(o);
                         (*env)->MonitorExit(env, o); FNJ_EXC_AT(); } break;
            /* 0xC4 wide */
            case 0xC4: {
                unsigned int wop = code[pc++];
                jint idx = (code[pc] << 8) | code[pc + 1];
                switch (wop) {
                case 0x15: st[sp++].i = va[idx].i; pc += 2; break;
                case 0x16: st[sp].j = va[idx].j; sp += 2; pc += 2; break;
                case 0x17: st[sp++].f = va[idx].f; pc += 2; break;
                case 0x18: st[sp].d = va[idx].d; sp += 2; pc += 2; break;
                case 0x19: st[sp++].l = va[idx].l; pc += 2; break;
                case 0x36: va[idx].i = st[--sp].i; pc += 2; break;
                case 0x37: sp -= 2; va[idx].j = st[sp].j; pc += 2; break;
                case 0x38: va[idx].f = st[--sp].f; pc += 2; break;
                case 0x39: sp -= 2; va[idx].d = st[sp].d; pc += 2; break;
                case 0x3A: va[idx].l = st[--sp].l; pc += 2; break;
                case 0x84: { jint cst = (jint)(int16_t)((code[pc + 2] << 8) | code[pc + 3]);
                             va[idx].i = (jint)((uint32_t)va[idx].i + (uint32_t)cst); pc += 4; } break;
                default: goto bad_stream;   /* ret and anything else */
                }
                break;
            }
            /* 0xC5 multianewarray */
            case 0xC5: { jint nd = code[pc + 2]; jint dims[FNJ_MAX_DIMS], di;
                         r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 3;
                         if (nd < 1 || nd > FNJ_MAX_DIMS || nd > sp || !g_reflectArray || !g_multiNew) {
                             fnj_throw_by_name(env, "java/lang/InternalError", "fnj: bad multianewarray");
                             goto dispatch;
                         }
                         for (di = nd - 1; di >= 0; di--) dims[di] = st[--sp].i;
                         { jclass comp = fnj_class(env, fnj_clss[r & 0x0FFFFFFF]);
                           if (!comp) goto dispatch;
                           /* The constant pool entry is the full array class, but newInstance
                              wants the component type. Passing the array class doubled the
                              dimensionality of every result. multianewarray allocates only the
                              leading nd dimensions, so nd can be less than the total; stripping
                              exactly nd levels is correct in both cases. */
                           if (!g_getComponentType) {
                               fnj_throw_by_name(env, "java/lang/InternalError", "fnj: getComponentType unavailable");
                               goto dispatch;
                           }
                           for (di = 0; di < nd && comp; di++) {
                               jclass up = (jclass)(*env)->CallObjectMethod(env, comp, g_getComponentType);
                               if (di > 0) (*env)->DeleteLocalRef(env, comp);
                               FNJ_EXC_AT();
                               comp = up;
                           }
                           if (!comp) {
                               fnj_throw_by_name(env, "java/lang/InternalError", "fnj: multianewarray component type");
                               goto dispatch;
                           }
                           { jintArray da = (*env)->NewIntArray(env, nd);
                             if (!da) { (*env)->DeleteLocalRef(env, comp); goto dispatch; }
                             (*env)->SetIntArrayRegion(env, da, 0, nd, dims);
                             { jvalue margs[2]; margs[0].l = comp; margs[1].l = da;
                               a.l = (*env)->CallStaticObjectMethodA(env, g_reflectArray, g_multiNew, margs);
                               (*env)->DeleteLocalRef(env, comp);
                               (*env)->DeleteLocalRef(env, da);
                               FNJ_EXC_AT(); FNJ_OWN(a.l); st[sp++] = a; } } } } break;
            /* 0xC6/0xC7 ifnull/ifnonnull */
            case 0xC6: case 0xC7: { jobject o = st[--sp].l;
                                    off = (int16_t)((code[pc] << 8) | code[pc + 1]);
                                    if (op == 0xC6 ? (o == NULL) : (o != NULL)) pc = pcOp + off; else pc += 2; } break;
            /* 0xC8 goto_w */
            case 0xC8: off = g4s(code, pc); pc = pcOp + off; break;

            default: goto bad_stream;
            }
        }
        continue;

    next:
        continue;

    dispatch: {
        jobject t = (*env)->ExceptionOccurred(env);
        if (t) {
            (*env)->ExceptionClear(env);
            FNJ_OWN(t);
            {
                jint h = fnj_find_handler(env, md, pcOp, t);
                if (h >= 0) { sp = 0; st[sp++].l = t; pc = h; continue; }
                if (h == -2) goto uncaught;
            }
            (*env)->Throw(env, t);
        }
        goto uncaught;
    }

    bad_stream:
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: corrupt stream");
        goto dispatch;

    done:
        fnj_set_ctx(context.previous); free(context.classes);
        (*env)->PopLocalFrame(env, NULL);
        return res;

    done_obj:
        fnj_set_ctx(context.previous); free(context.classes);
        res.v.l = (*env)->PopLocalFrame(env, res.v.l);
        return res;

    uncaught:
        fnj_set_ctx(context.previous); free(context.classes);
        (*env)->PopLocalFrame(env, NULL);
        res.threw = 1;
        return res;
    }
}

/* ---------------- Tier 1 Direct Native AOT runtime helpers ---------------- */

uint32_t fnj_aot_mba_zero(void) {
    return g_mba_zero;
}

jint fnj_aot_push_frame(JNIEnv* env, jint cap) {
    typedef jint (JNICALL *fn_t)(JNIEnv*, jint);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_PUSH_LOCAL_FRAME);
    return fn ? fn(env, cap) : (*env)->PushLocalFrame(env, cap);
}

jobject fnj_aot_pop_frame(JNIEnv* env, jobject ret) {
    typedef jobject (JNICALL *fn_t)(JNIEnv*, jobject);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_POP_LOCAL_FRAME);
    return fn ? fn(env, ret) : (*env)->PopLocalFrame(env, ret);
}

void fnj_aot_sweep(JNIEnv* env, jobject* owned, jint* ownedCount, jobject** liveSlots, jint liveCount) {
    jint i, j, kept = 0, n = *ownedCount;
    for (i = 0; i < n; i++) {
        jobject ref = owned[i];
        int live = 0;
        for (j = 0; j < liveCount && !live; j++) {
            if (*liveSlots[j] == ref) live = 1;
        }
        if (live) owned[kept++] = ref;
        else if (ref) (*env)->DeleteLocalRef(env, ref);
    }
    *ownedCount = kept;
}

static void fnj_nvm_sweep(JNIEnv* env, jobject* owned, jint* ownedCount, jobject* rBank, uint32_t rCount);

void fnj_trk_init(fnj_ref_tracker* trk) {
    trk->items = trk->inlineBuf;
    trk->count = 0;
    trk->cap = (jint)(sizeof(trk->inlineBuf) / sizeof(trk->inlineBuf[0]));
}

void fnj_trk_free(fnj_ref_tracker* trk) {
    if (trk->items && trk->items != trk->inlineBuf) free(trk->items);
    trk->items = trk->inlineBuf;
    trk->count = 0;
    trk->cap = (jint)(sizeof(trk->inlineBuf) / sizeof(trk->inlineBuf[0]));
}

static jint fnj_trk_grow(JNIEnv* env, fnj_ref_tracker* trk) {
    if (trk->cap > INT32_MAX / 2) {
        if (env && !(*env)->ExceptionCheck(env))
            fnj_throw_by_name(env, "java/lang/OutOfMemoryError", "fnj: ref tracker overflow");
        return -1;
    }
    jint newCap = trk->cap * 2;
    jobject* next;
    if (trk->items == trk->inlineBuf) {
        next = (jobject*)malloc((size_t)newCap * sizeof(jobject));
        if (next && trk->count > 0) memcpy(next, trk->inlineBuf, (size_t)trk->count * sizeof(jobject));
    } else {
        next = (jobject*)realloc(trk->items, (size_t)newCap * sizeof(jobject));
    }
    if (!next) {
        if (env && !(*env)->ExceptionCheck(env))
            fnj_throw_by_name(env, "java/lang/OutOfMemoryError", "fnj: ref tracker OOM");
        return -1;
    }
    trk->items = next;
    trk->cap = newCap;
    return 0;
}

jint fnj_trk_own_slots(JNIEnv* env, fnj_ref_tracker* trk, jobject ref, jobject** liveSlots, jint liveCount) {
    if (!ref) return 0;
    for (jint i = 0; i < trk->count; i++) {
        if (trk->items[i] == ref) return 0;
    }
    if (trk->count >= trk->cap) {
        fnj_aot_sweep(env, trk->items, &trk->count, liveSlots, liveCount);
        if (trk->count >= (trk->cap * 3) / 4) {
            if (fnj_trk_grow(env, trk) != 0) return -1;
        }
    }
    trk->items[trk->count++] = ref;
    return 0;
}

jint fnj_trk_own_bank(JNIEnv* env, fnj_ref_tracker* trk, jobject ref, jobject* rBank, uint32_t rCount) {
    if (!ref) return 0;
    for (jint i = 0; i < trk->count; i++) {
        if (trk->items[i] == ref) return 0;
    }
    if (trk->count >= trk->cap) {
        fnj_nvm_sweep(env, trk->items, &trk->count, rBank, rCount);
        if (trk->count >= (trk->cap * 3) / 4) {
            if (fnj_trk_grow(env, trk) != 0) return -1;
        }
    }
    trk->items[trk->count++] = ref;
    return 0;
}

jint fnj_aot_ishr(jint value, jint shift) { return fnj_ishr(value, shift); }
jlong fnj_aot_lshr(jlong value, jint shift) { return fnj_lshr(value, shift); }
jint fnj_aot_idiv(jint a, jint b) { return fnj_idiv(a, b); }
jint fnj_aot_irem(jint a, jint b) { return fnj_irem(a, b); }
jlong fnj_aot_ldiv(jlong a, jlong b) { return fnj_ldiv(a, b); }
jlong fnj_aot_lrem(jlong a, jlong b) { return fnj_lrem(a, b); }
jint fnj_aot_f2i(jfloat v) { return fnj_f2i(v); }
jlong fnj_aot_f2l(jfloat v) { return fnj_f2l(v); }
jint fnj_aot_d2i(jdouble v) { return fnj_d2i(v); }
jlong fnj_aot_d2l(jdouble v) { return fnj_d2l(v); }
jfloat fnj_aot_frem(jfloat a, jfloat b) { return fmodf(a, b); }
jdouble fnj_aot_drem(jdouble a, jdouble b) { return fmod(a, b); }

jboolean fnj_aot_exc_check(JNIEnv* env) {
    typedef jboolean (JNICALL *fn_t)(JNIEnv*);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_EXCEPTION_CHECK);
    return fn ? fn(env) : (*env)->ExceptionCheck(env);
}

jobject fnj_aot_exc_take(JNIEnv* env) {
    typedef jthrowable (JNICALL *occ_t)(JNIEnv*);
    typedef void (JNICALL *clr_t)(JNIEnv*);
    occ_t occ = (occ_t)fnj_jfn(FNJ_J_EXCEPTION_OCCURRED);
    clr_t clr = (clr_t)fnj_jfn(FNJ_J_EXCEPTION_CLEAR);
    jthrowable ex = occ ? occ(env) : (*env)->ExceptionOccurred(env);
    if (clr) clr(env); else (*env)->ExceptionClear(env);
    return (jobject)ex;
}

void fnj_aot_rethrow(JNIEnv* env, jobject ex) {
    typedef jint (JNICALL *th_t)(JNIEnv*, jthrowable);
    th_t fn = (th_t)fnj_jfn(FNJ_J_THROW);
    if (fn) fn(env, (jthrowable)ex); else (*env)->Throw(env, (jthrowable)ex);
}

void fnj_aot_throw_arith(JNIEnv* env) {
    fnj_throw_by_name(env, "java/lang/ArithmeticException", "/ by zero");
}

void fnj_aot_throw_npe(JNIEnv* env) {
    fnj_throw_by_name(env, "java/lang/NullPointerException", NULL);
}

void fnj_aot_throw_obj(JNIEnv* env, jobject ex) {
    if (!ex) fnj_throw_by_name(env, "java/lang/NullPointerException", NULL);
    else fnj_aot_rethrow(env, ex);
}

jint fnj_aot_catch_match(JNIEnv* env, jobject ex, jint catchStrIdx, jint callerStrIdx) {
    if (catchStrIdx < 0) return 1;
    jclass cc = fnj_catch_class(env, catchStrIdx, callerStrIdx);
    if (!cc) return -1;
    typedef jboolean (JNICALL *io_t)(JNIEnv*, jobject, jclass);
    io_t io = (io_t)fnj_jfn(FNJ_J_IS_INSTANCE_OF);
    jboolean ok = io ? io(env, ex, cc) : (*env)->IsInstanceOf(env, ex, cc);
    (*env)->DeleteLocalRef(env, cc);
    return ok ? 1 : 0;
}

jboolean fnj_aot_is_same_obj(JNIEnv* env, jobject a, jobject b) {
    if (a == b) return JNI_TRUE;
    if (!a || !b) return JNI_FALSE;
    typedef jboolean (JNICALL *fn_t)(JNIEnv*, jobject, jobject);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_IS_SAME_OBJECT);
    return fn ? fn(env, a, b) : (*env)->IsSameObject(env, a, b);
}

jstring fnj_aot_str(JNIEnv* env, jint strIdx) { return fnj_str_obj(env, strIdx); }
jobject fnj_aot_cls(JNIEnv* env, jint strIdx) { return (jobject)fnj_class(env, strIdx); }

jobject fnj_aot_new_obj(JNIEnv* env, jint strIdx, jint callerStrIdx) {
    if (!g_classClass) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: Class unavailable");
        return NULL;
    }
    jclass c = fnj_catch_class(env, strIdx, callerStrIdx);
    if (!c) return NULL;
    jmethodID modifiers = g_getModifiers ? g_getModifiers : (*env)->GetMethodID(env, g_classClass, "getModifiers", "()I");
    if (!modifiers) { (*env)->DeleteLocalRef(env, c); return NULL; }
    jint flags = (*env)->CallIntMethod(env, c, modifiers);
    if ((*env)->ExceptionCheck(env)) { (*env)->DeleteLocalRef(env, c); return NULL; }
    if (flags & 0x600) {
        (*env)->DeleteLocalRef(env, c);
        fnj_throw_by_name(env, "java/lang/InstantiationError", NULL);
        return NULL;
    }
    typedef jobject (JNICALL *ao_t)(JNIEnv*, jclass);
    ao_t ao = (ao_t)fnj_jfn(FNJ_J_ALLOC_OBJECT);
    jobject out = ao ? ao(env, c) : (*env)->AllocObject(env, c);
    (*env)->DeleteLocalRef(env, c);
    return out;
}

jobject fnj_aot_checkcast(JNIEnv* env, jobject obj, jint strIdx) {
    if (!obj) return NULL;
    jclass c = fnj_class(env, strIdx);
    if (!c) return NULL;
    typedef jboolean (JNICALL *io_t)(JNIEnv*, jobject, jclass);
    io_t io = (io_t)fnj_jfn(FNJ_J_IS_INSTANCE_OF);
    jboolean ok = io ? io(env, obj, c) : (*env)->IsInstanceOf(env, obj, c);
    if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, c);
    if (!ok) { fnj_throw_by_name(env, "java/lang/ClassCastException", fnj_str_at(strIdx)); return NULL; }
    return obj;
}

jint fnj_aot_instanceof(JNIEnv* env, jobject obj, jint strIdx) {
    if (!obj) return 0;
    jclass c = fnj_class(env, strIdx);
    if (!c) return 0;
    typedef jboolean (JNICALL *io_t)(JNIEnv*, jobject, jclass);
    io_t io = (io_t)fnj_jfn(FNJ_J_IS_INSTANCE_OF);
    jboolean ok = io ? io(env, obj, c) : (*env)->IsInstanceOf(env, obj, c);
    if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, c);
    return ok ? 1 : 0;
}

jint fnj_aot_arrlen(JNIEnv* env, jobject arr) {
    if (!arr) { fnj_aot_throw_npe(env); return 0; }
    typedef jsize (JNICALL *fn_t)(JNIEnv*, jarray);
    fn_t fn = (fn_t)fnj_jfn(FNJ_J_GET_ARRAY_LENGTH);
    return (jint)(fn ? fn(env, (jarray)arr) : (*env)->GetArrayLength(env, (jarray)arr));
}

jobject fnj_aot_new_prim_arr(JNIEnv* env, jint atype, jint len) {
    if (len < 0) { fnj_throw_by_name(env, "java/lang/NegativeArraySizeException", NULL); return NULL; }
    switch (atype) {
        case 4:  return (*env)->NewBooleanArray(env, len);
        case 5:  return (*env)->NewCharArray(env, len);
        case 6:  return (*env)->NewFloatArray(env, len);
        case 7:  return (*env)->NewDoubleArray(env, len);
        case 8:  return (*env)->NewByteArray(env, len);
        case 9:  return (*env)->NewShortArray(env, len);
        case 10: return (*env)->NewIntArray(env, len);
        case 11: return (*env)->NewLongArray(env, len);
        default: fnj_throw_by_name(env, "java/lang/InternalError", "fnj: bad prim array type"); return NULL;
    }
}

jobject fnj_aot_new_ref_arr(JNIEnv* env, jint strIdx, jint len) {
    if (len < 0) { fnj_throw_by_name(env, "java/lang/NegativeArraySizeException", NULL); return NULL; }
    jclass c = fnj_class(env, strIdx);
    if (!c) return NULL;
    jobject out = (*env)->NewObjectArray(env, len, c, NULL);
    if (!fnj_get_ctx()) (*env)->DeleteLocalRef(env, c);
    return out;
}

jobject fnj_aot_multi_new_arr(JNIEnv* env, jint strIdx, jint ndims, const jint* dims) {
    jint di;
    if (ndims <= 0 || ndims > FNJ_MAX_DIMS || !g_getComponentType || !g_reflectArray || !g_multiNew) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: invalid multianewarray dimensions");
        return NULL;
    }
    for (di = 0; di < ndims; di++) {
        if (dims[di] < 0) { fnj_throw_by_name(env, "java/lang/NegativeArraySizeException", NULL); return NULL; }
    }
    jclass comp = fnj_class(env, strIdx);
    if (!comp) return NULL;
    for (di = 0; di < ndims; di++) {
        jclass next = (jclass)(*env)->CallObjectMethod(env, comp, g_getComponentType);
        if (di > 0 || !fnj_get_ctx()) (*env)->DeleteLocalRef(env, comp);
        comp = next;
        if ((*env)->ExceptionCheck(env)) {
            if (comp) (*env)->DeleteLocalRef(env, comp);
            return NULL;
        }
        if (!comp) {
            fnj_throw_by_name(env, "java/lang/InternalError", "fnj: multianewarray component type");
            return NULL;
        }
    }
    jintArray da = (*env)->NewIntArray(env, ndims);
    if (!da) { (*env)->DeleteLocalRef(env, comp); return NULL; }
    (*env)->SetIntArrayRegion(env, da, 0, ndims, dims);
    jvalue margs[2]; margs[0].l = comp; margs[1].l = da;
    jobject out = (*env)->CallStaticObjectMethodA(env, g_reflectArray, g_multiNew, margs);
    (*env)->DeleteLocalRef(env, comp);
    (*env)->DeleteLocalRef(env, da);
    return out;
}

static int fnj_aot_check_bounds(JNIEnv* env, jobject arr, jint idx) {
    if (!arr) { fnj_aot_throw_npe(env); return 0; }
    jsize len = (*env)->GetArrayLength(env, (jarray)arr);
    if (idx < 0 || idx >= len) { fnj_throw_by_name(env, "java/lang/ArrayIndexOutOfBoundsException", NULL); return 0; }
    return 1;
}

jint fnj_aot_baload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0;
    if (g_boolArray && (*env)->IsInstanceOf(env, arr, g_boolArray)) {
        jboolean v = 0; (*env)->GetBooleanArrayRegion(env, (jbooleanArray)arr, idx, 1, &v); return v ? 1 : 0;
    }
    jbyte v = 0; (*env)->GetByteArrayRegion(env, (jbyteArray)arr, idx, 1, &v); return (jint)v;
}
jint fnj_aot_caload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0;
    jchar v = 0; (*env)->GetCharArrayRegion(env, (jcharArray)arr, idx, 1, &v); return (jint)v;
}
jint fnj_aot_saload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0;
    jshort v = 0; (*env)->GetShortArrayRegion(env, (jshortArray)arr, idx, 1, &v); return (jint)v;
}
jint fnj_aot_iaload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0;
    jint v = 0; (*env)->GetIntArrayRegion(env, (jintArray)arr, idx, 1, &v); return v;
}
jlong fnj_aot_laload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0;
    jlong v = 0; (*env)->GetLongArrayRegion(env, (jlongArray)arr, idx, 1, &v); return v;
}
jfloat fnj_aot_faload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0.0f;
    jfloat v = 0.0f; (*env)->GetFloatArrayRegion(env, (jfloatArray)arr, idx, 1, &v); return v;
}
jdouble fnj_aot_daload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return 0.0;
    jdouble v = 0.0; (*env)->GetDoubleArrayRegion(env, (jdoubleArray)arr, idx, 1, &v); return v;
}
jobject fnj_aot_aaload(JNIEnv* env, jobject arr, jint idx) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return NULL;
    return (*env)->GetObjectArrayElement(env, (jobjectArray)arr, idx);
}

void fnj_aot_bastore(JNIEnv* env, jobject arr, jint idx, jint v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    if (g_boolArray && (*env)->IsInstanceOf(env, arr, g_boolArray)) {
        jboolean b = (jboolean)(v & 1); (*env)->SetBooleanArrayRegion(env, (jbooleanArray)arr, idx, 1, &b);
    } else {
        jbyte b = (jbyte)v; (*env)->SetByteArrayRegion(env, (jbyteArray)arr, idx, 1, &b);
    }
}
void fnj_aot_castore(JNIEnv* env, jobject arr, jint idx, jint v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    jchar c = (jchar)v; (*env)->SetCharArrayRegion(env, (jcharArray)arr, idx, 1, &c);
}
void fnj_aot_sastore(JNIEnv* env, jobject arr, jint idx, jint v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    jshort s = (jshort)v; (*env)->SetShortArrayRegion(env, (jshortArray)arr, idx, 1, &s);
}
void fnj_aot_iastore(JNIEnv* env, jobject arr, jint idx, jint v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    (*env)->SetIntArrayRegion(env, (jintArray)arr, idx, 1, &v);
}
void fnj_aot_lastore(JNIEnv* env, jobject arr, jint idx, jlong v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    (*env)->SetLongArrayRegion(env, (jlongArray)arr, idx, 1, &v);
}
void fnj_aot_fastore(JNIEnv* env, jobject arr, jint idx, jfloat v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    (*env)->SetFloatArrayRegion(env, (jfloatArray)arr, idx, 1, &v);
}
void fnj_aot_dastore(JNIEnv* env, jobject arr, jint idx, jdouble v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    (*env)->SetDoubleArrayRegion(env, (jdoubleArray)arr, idx, 1, &v);
}
void fnj_aot_aastore(JNIEnv* env, jobject arr, jint idx, jobject v) {
    if (!fnj_aot_check_bounds(env, arr, idx)) return;
    (*env)->SetObjectArrayElement(env, (jobjectArray)arr, idx, v);
}

fnj_slot fnj_aot_getfield(JNIEnv* env, jint fslot, jobject obj, jint isStatic) {
    fnj_slot z; z.j = 0;
    if (!isStatic && !obj) { fnj_aot_throw_npe(env); return z; }
    return fnj_get_field(env, fslot, obj, isStatic);
}

void fnj_aot_putfield(JNIEnv* env, jint fslot, jobject obj, fnj_slot v, jint isStatic) {
    if (!isStatic && !obj) { fnj_aot_throw_npe(env); return; }
    fnj_put_field(env, fslot, obj, isStatic, v);
}

fnj_slot fnj_aot_call(JNIEnv* env, jint mslot, jobject self, jint mode, jvalue* args) {
    fnj_slot z; z.j = 0;
    if (mode != 2 && !self) { fnj_aot_throw_npe(env); return z; }
    return fnj_call(env, mslot, self, NULL, mode, args);
}

/* ============================================================================
 * Tier 2 Native Register VM (FNJV ABI v1)
 * - Native uint64_t w[] / jobject r[] register banks (zero Java heap frame)
 * - Per-build 256-entry opcode bijection + 16 fused superinstructions
 * - Rolling per-method keystream decryption with silent integrity poisoning
 * - Computed-goto threaded dispatch (GCC/Clang/Zig) + portable switch fallback
 * ============================================================================ */

#define FNJ_NVM_OP_COUNT 85u
#define FNJ_NVM_FLAG_STATIC    1u
#define FNJ_NVM_FLAG_JNI_FRAME 2u
#define FNJ_NVM_FLAG_SWEEP     4u

typedef struct {
    uint32_t startPc;
    uint32_t endPc;
    uint32_t handlerPc;
    int32_t  catchStrIdx;
    uint32_t excReg;
} fnj_nvm_handler;

typedef struct {
    uint32_t defIdx;
    int32_t  callerStrIdx;
    uint32_t retKind;
    uint32_t flags;
    uint32_t wCount;
    uint32_t rCount;
    uint32_t methodKey;
    uint32_t paramCount;
    uint32_t codeLen;
    uint32_t const64Count;
    uint32_t handlerCount;
    uint32_t* paramSpecs;
    uint32_t* code;          /* stays rolling-encrypted in memory */
    uint64_t* const64;       /* stays rolling-encrypted in memory */
    fnj_nvm_handler* handlers;
} fnj_nvm_prog;

static uint8_t g_nvm_inv_perm[256];
static fnj_nvm_prog* g_nvm_progs;
static uint32_t g_nvm_prog_count;
static fnj_nvm_prog** g_nvm_by_def;
static uint32_t g_nvm_by_def_len;

uint32_t fnj_nvm_ks(uint32_t methodKey, uint32_t pc) {
    uint32_t t = methodKey ^ (pc * 0x9E3779B9u);
    t *= 0x01000193u;
    t ^= (t >> 15);
    t *= 0x85EBCA6Bu;
    t ^= (t >> 13);
    return t;
}

static uint64_t fnj_nvm_ks64(uint32_t methodKey, uint32_t idx) {
    uint32_t k = methodKey ^ 0x517CC1B7u;
    uint64_t hi = (uint64_t)fnj_nvm_ks(k, idx * 2u);
    uint64_t lo = (uint64_t)fnj_nvm_ks(k, idx * 2u + 1u);
    return (hi << 32) | lo;
}

static int fnj_nvm_read_u32(const unsigned char* buf, size_t len, size_t* pos, uint32_t* out) {
    if (*pos + 4u > len) return -1;
    *out = fnj_le32(buf + *pos);
    *pos += 4u;
    return 0;
}

static int fnj_nvm_read_u64(const unsigned char* buf, size_t len, size_t* pos, uint64_t* out) {
    uint32_t lo = 0, hi = 0;
    if (fnj_nvm_read_u32(buf, len, pos, &lo) != 0 || fnj_nvm_read_u32(buf, len, pos, &hi) != 0) return -1;
    *out = ((uint64_t)hi << 32) | (uint64_t)lo;
    return 0;
}

static int fnj_nvm_insn_len(uint8_t op, uint8_t sub, const uint32_t* encCode, uint32_t codeLen, uint32_t mkey, uint32_t pc) {
    switch (op) {
    case 0: case 6: case 65: case 66: case 67: case 68:
        return 1;
    case 1: case 2: case 3: case 4: case 5: case 7: case 8:
    case 9: case 10: case 11: case 12: case 13: case 14: case 15: case 16: case 17: case 18: case 19: case 20:
    case 21: case 22: case 23: case 24: case 25: case 26: case 27: case 28: case 29: case 30: case 31: case 32:
    case 33: case 34: case 35: case 36: case 37: case 38:
    case 39: case 40: case 41: case 42: case 43: case 44:
    case 45: case 46: case 47: case 48: case 51: case 52: case 53: case 59: case 60: case 63:
        return 2;
    case 49: case 54: case 55: case 56: case 57: case 61: case 62:
    case 69: case 70: case 71: case 72: case 73: case 74: case 75: case 76: case 77:
    case 78: case 79: case 80: case 81: case 82: case 83:
        return 3;
    case 84:
        return 4;
    case 50: /* MULTI_NEW_ARR: w0 + strIdx + ndims */
        if (sub == 0 || sub > FNJ_MAX_DIMS) return -1;
        return 2 + (int)sub;
    case 58: { /* CALL: w0 + mslot + (nArgs|selfR<<16) + nArgs */
        if (pc + 3u > codeLen) return -1;
        uint32_t w2 = encCode[pc + 2u] ^ fnj_nvm_ks(mkey, pc + 2u);
        uint32_t nArgs = w2 & 0xFFFFu;
        if (nArgs > FNJ_MAX_ARGS) return -1;
        return 3 + (int)nArgs;
    }
    case 64: { /* SWITCH: w0 + defaultPc + nCases + 2*nCases */
        if (pc + 3u > codeLen) return -1;
        uint32_t nCases = encCode[pc + 2u] ^ fnj_nvm_ks(mkey, pc + 2u);
        if (nCases > 65536u) return -1;
        return 3 + (int)(nCases * 2u);
    }
    default:
        return -1;
    }
}

void fnj_nvm_dispose(void) {
    if (g_nvm_progs) {
        for (uint32_t i = 0; i < g_nvm_prog_count; i++) {
            free(g_nvm_progs[i].paramSpecs);
            free(g_nvm_progs[i].code);
            free(g_nvm_progs[i].const64);
            free(g_nvm_progs[i].handlers);
        }
        free(g_nvm_progs);
        g_nvm_progs = NULL;
    }
    free(g_nvm_by_def);
    g_nvm_by_def = NULL;
    g_nvm_prog_count = 0;
    g_nvm_by_def_len = 0;
}

static uint8_t fnj_desc_type_sort(const char** p) {
    const char* d = *p;
    if (!d || !*d) return 255u;
    char c = *d++;
    switch (c) {
    case 'V': *p = d; return 0u;
    case 'Z': *p = d; return 1u;
    case 'B': *p = d; return 2u;
    case 'C': *p = d; return 3u;
    case 'S': *p = d; return 4u;
    case 'I': *p = d; return 5u;
    case 'J': *p = d; return 6u;
    case 'F': *p = d; return 7u;
    case 'D': *p = d; return 8u;
    case 'L':
        if (*d == ';' || !*d) return 255u;
        while (*d && *d != ';') d++;
        if (*d != ';') return 255u;
        *p = d + 1;
        return 9u;
    case '[': {
        uint32_t dims = 1;
        while (*d == '[') { d++; if (++dims > 255u) return 255u; }
        if (!*d || *d == 'V') return 255u;
        *p = d;
        uint8_t elem = fnj_desc_type_sort(p);
        if (elem == 0u || elem == 255u) return 255u;
        return 9u;
    }
    default:
        return 255u;
    }
}

/* A generated JNI stub supplies exactly the arguments in its method descriptor. */
static int fnj_nvm_entry_matches(const fnj_nvm_prog* p, const fnj_mdef* md, const char* desc) {
    int isStatic = (p->flags & FNJ_NVM_FLAG_STATIC) != 0u;
    if (md->isStatic != isStatic || p->retKind > 9u || md->retKind != (jint)p->retKind
            || !desc || *desc++ != '(' || (!isStatic && p->paramCount == 0u)) return 0;

    for (uint32_t k = 0; k < p->paramCount; k++) {
        uint32_t reg = p->paramSpecs[k] >> 16;
        uint32_t kind = p->paramSpecs[k] & 0xFFFFu;
        uint8_t expectedKind = (!isStatic && k == 0u) ? 9u : fnj_desc_type_sort(&desc);
        if (expectedKind < 1u || expectedKind > 9u || kind != expectedKind
                || reg >= (kind == 9u ? p->rCount : p->wCount)) return 0;
    }
    if (*desc++ != ')') return 0;
    return fnj_desc_type_sort(&desc) == p->retKind && *desc == '\0';
}

jint fnj_nvm_load_buffer(const unsigned char* plain, jint plainLen, jint expectedCount) {
    fnj_nvm_dispose();
    if (!plain || plainLen < 272 || expectedCount < 0) return -1;
    size_t len = (size_t)plainLen;
    uint32_t mz = g_mba_zero;
    uint32_t magic_v = (0x564A4E46u ^ 0x3C69A55Au) ^ (mz + 0x3C69A55Au);
    if (fnj_le32(plain) != magic_v) return -2;
    size_t pos = 4u;
    uint32_t version = 0, progCount = 0, opMask = 0;
    if (fnj_nvm_read_u32(plain, len, &pos, &version) != 0
            || fnj_nvm_read_u32(plain, len, &pos, &progCount) != 0
            || fnj_nvm_read_u32(plain, len, &pos, &opMask) != 0) return -2;
    if (version != 1u || progCount != (uint32_t)expectedCount || progCount > 65536u) return -3;
    if (pos + 256u > len) return -2;
    for (uint32_t i = 0; i < 256u; i++) {
        g_nvm_inv_perm[i] = (uint8_t)(plain[pos + i] ^ ((opMask + i * 31u) & 0xFFu));
    }
    pos += 256u;
    if (progCount == 0u) return (pos == len) ? 0 : -4;

    fnj_nvm_prog* progs = (fnj_nvm_prog*)calloc(progCount, sizeof(fnj_nvm_prog));
    if (!progs) return -5;
    uint32_t maxDef = 0;

    for (uint32_t i = 0; i < progCount; i++) {
        fnj_nvm_prog* p = &progs[i];
        uint32_t callerU = 0;
        if (fnj_nvm_read_u32(plain, len, &pos, &p->defIdx) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &callerU) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->retKind) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->flags) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->wCount) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->rCount) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->methodKey) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->paramCount) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->codeLen) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->const64Count) != 0
                || fnj_nvm_read_u32(plain, len, &pos, &p->handlerCount) != 0) goto fail;
        p->callerStrIdx = (int32_t)callerU;
        if (p->callerStrIdx < 0 || p->callerStrIdx >= fnj_str_count) goto fail;
        if (p->wCount == 0u || p->wCount > 4096u || p->rCount == 0u || p->rCount > 4096u
                || p->paramCount > FNJ_MAX_ARGS || p->codeLen == 0u || p->codeLen > 1048576u
                || p->const64Count > 65536u || p->handlerCount > 65536u || p->defIdx > 1048576u) goto fail;
        if (fnj_mdef_count <= 0 || p->defIdx >= (uint32_t)fnj_mdef_count) goto fail;
        const fnj_mdef* md = &fnj_mdefs[p->defIdx];
        if (p->defIdx > maxDef) maxDef = p->defIdx;

        if (p->paramCount > 0u) {
            p->paramSpecs = (uint32_t*)malloc(p->paramCount * sizeof(uint32_t));
            if (!p->paramSpecs) goto fail;
            for (uint32_t k = 0; k < p->paramCount; k++) {
                if (fnj_nvm_read_u32(plain, len, &pos, &p->paramSpecs[k]) != 0) goto fail;
            }
        }
        if (!fnj_nvm_entry_matches(p, md, fnj_str_at(md->descStr))) goto fail;
        p->code = (uint32_t*)malloc(p->codeLen * sizeof(uint32_t));
        if (!p->code) goto fail;
        for (uint32_t k = 0; k < p->codeLen; k++) {
            if (fnj_nvm_read_u32(plain, len, &pos, &p->code[k]) != 0) goto fail;
        }
        if (p->const64Count > 0u) {
            p->const64 = (uint64_t*)malloc(p->const64Count * sizeof(uint64_t));
            if (!p->const64) goto fail;
            for (uint32_t k = 0; k < p->const64Count; k++) {
                if (fnj_nvm_read_u64(plain, len, &pos, &p->const64[k]) != 0) goto fail;
            }
        }
        if (p->handlerCount > 0u) {
            p->handlers = (fnj_nvm_handler*)malloc(p->handlerCount * sizeof(fnj_nvm_handler));
            if (!p->handlers) goto fail;
            for (uint32_t k = 0; k < p->handlerCount; k++) {
                uint32_t cs = 0;
                if (fnj_nvm_read_u32(plain, len, &pos, &p->handlers[k].startPc) != 0
                        || fnj_nvm_read_u32(plain, len, &pos, &p->handlers[k].endPc) != 0
                        || fnj_nvm_read_u32(plain, len, &pos, &p->handlers[k].handlerPc) != 0
                        || fnj_nvm_read_u32(plain, len, &pos, &cs) != 0
                        || fnj_nvm_read_u32(plain, len, &pos, &p->handlers[k].excReg) != 0) goto fail;
                p->handlers[k].catchStrIdx = (int32_t)cs;
                if (p->handlers[k].catchStrIdx != -1
                        && (p->handlers[k].catchStrIdx < 0 || p->handlers[k].catchStrIdx >= fnj_str_count)) goto fail;
                if (p->handlers[k].excReg >= p->rCount) goto fail;
            }
        }

        /* Pass 1: verify instruction framing, collect valid boundary bitset, and require terminal final op. */
        uint8_t* bounds = (uint8_t*)calloc(p->codeLen, 1u);
        if (!bounds) goto fail;
        uint32_t pc = 0u;
        uint8_t lastOp = 0u;
        int valid = 1;
        while (pc < p->codeLen) {
            bounds[pc] = 1u;
            uint32_t w0 = p->code[pc] ^ fnj_nvm_ks(p->methodKey, pc);
            uint8_t op = g_nvm_inv_perm[w0 & 0xFFu];
            uint8_t sub = (uint8_t)((w0 >> 8) & 0xFFu);
            if (op >= FNJ_NVM_OP_COUNT) { valid = 0; break; }
            int ilen = fnj_nvm_insn_len(op, sub, p->code, p->codeLen, p->methodKey, pc);
            if (ilen <= 0 || pc + (uint32_t)ilen > p->codeLen) { valid = 0; break; }
            lastOp = op;
            pc += (uint32_t)ilen;
        }
        if (!valid || pc != p->codeLen
                || !(lastOp == 59u || lastOp == 64u || lastOp == 65u || lastOp == 66u || lastOp == 67u || lastOp == 68u)) {
            free(bounds); goto fail;
        }

        /* Pass 2: verify every branch / switch / handler target AND every register/pool/subop index. */
        pc = 0u;
        while (pc < p->codeLen) {
            uint32_t w0 = p->code[pc] ^ fnj_nvm_ks(p->methodKey, pc);
            uint8_t op = g_nvm_inv_perm[w0 & 0xFFu];
            uint8_t sub = (uint8_t)((w0 >> 8) & 0xFFu);
            uint16_t dr = (uint16_t)(w0 >> 16);
            int ilen = fnj_nvm_insn_len(op, sub, p->code, p->codeLen, p->methodKey, pc);
            uint32_t w1 = (ilen >= 2) ? (p->code[pc + 1u] ^ fnj_nvm_ks(p->methodKey, pc + 1u)) : 0u;
            uint32_t w2 = (ilen >= 3) ? (p->code[pc + 2u] ^ fnj_nvm_ks(p->methodKey, pc + 2u)) : 0u;
            /* Register, sub-opcode, and constant/pool index verification */
            switch (op) {
            case 1: case 20: case 32: case 38: case 44:
            case 69: case 70: case 71: case 72: case 73: case 74: case 75: case 76: case 77: case 78: case 79:
                if (dr >= p->wCount || w1 >= p->wCount) valid = 0;
                break;
            case 45:
                if (sub > 14u || dr >= p->wCount || w1 >= p->wCount) valid = 0;
                break;
            case 2:
                if (dr >= p->rCount || w1 >= p->rCount) valid = 0;
                break;
            case 54:
                if (dr >= p->rCount || w1 >= p->rCount || (int32_t)w2 < 0 || (int32_t)w2 >= fnj_str_count) valid = 0;
                break;
            case 3: case 5: case 64:
                if (dr >= p->wCount) valid = 0;
                break;
            case 60: case 83:
                if (sub > 5u || dr >= p->wCount) valid = 0;
                break;
            case 65:
                if (p->retKind != 0u) valid = 0;
                break;
            case 66:
                if (dr >= p->wCount || p->retKind < 1u || p->retKind > 8u) valid = 0;
                break;
            case 4:
                if (dr >= p->wCount || w1 >= p->const64Count) valid = 0;
                break;
            case 6: case 68:
                if (dr >= p->rCount) valid = 0;
                break;
            case 63:
                if (sub > 1u || dr >= p->rCount) valid = 0;
                break;
            case 67:
                if (dr >= p->rCount || p->retKind != 9u) valid = 0;
                break;
            case 7: case 8: case 53:
                if (dr >= p->rCount || (int32_t)w1 < 0 || (int32_t)w1 >= fnj_str_count) valid = 0;
                break;
            case 9: case 10: case 11: case 12: case 13: case 14: case 15: case 16: case 17: case 18: case 19:
            case 21: case 22: case 23: case 24: case 25: case 26: case 27: case 28: case 29: case 30: case 31:
            case 33: case 34: case 35: case 36: case 37:
            case 39: case 40: case 41: case 42: case 43: case 84:
                if (dr >= p->wCount || (w1 & 0xFFFFu) >= p->wCount || (w1 >> 16) >= p->wCount) valid = 0;
                break;
            case 46:
                if (sub > 4u || dr >= p->wCount || (w1 & 0xFFFFu) >= p->wCount || (w1 >> 16) >= p->wCount) valid = 0;
                break;
            case 80: case 81: case 82:
                if (dr >= p->wCount || (w1 & 0xFFFFu) >= p->wCount || (w1 >> 16) >= p->wCount || w2 >= p->wCount) valid = 0;
                break;
            case 47:
                if (dr >= p->wCount || w1 >= p->rCount) valid = 0;
                break;
            case 55:
                if (dr >= p->wCount || w1 >= p->rCount || (int32_t)w2 < 0 || (int32_t)w2 >= fnj_str_count) valid = 0;
                break;
            case 48:
                if (sub < 4u || sub > 11u || dr >= p->rCount || w1 >= p->wCount) valid = 0;
                break;
            case 49:
                if (dr >= p->rCount || w1 >= p->wCount || (int32_t)w2 < 0 || (int32_t)w2 >= fnj_str_count) valid = 0;
                break;
            case 50:
                if (dr >= p->rCount || (int32_t)w1 < 0 || (int32_t)w1 >= fnj_str_count) { valid = 0; break; }
                for (uint32_t k = 0; k < sub; k++) {
                    if ((p->code[pc + 2u + k] ^ fnj_nvm_ks(p->methodKey, pc + 2u + k)) >= p->wCount) { valid = 0; break; }
                }
                break;
            case 51: case 52:
                if (sub > 7u || (sub == 7u ? (dr >= p->rCount) : (dr >= p->wCount))
                        || (w1 & 0xFFFFu) >= p->rCount || (w1 >> 16) >= p->wCount) valid = 0;
                break;
            case 56: case 57: {
                uint8_t sort = (uint8_t)((sub >> 1) & 0xFu);
                if ((sub >> 5) != 0u || sort < 1u || sort > 9u
                        || (int32_t)w2 < 0 || (int32_t)w2 >= fnj_fref_count
                        || (sort == 9u ? (dr >= p->rCount) : (dr >= p->wCount))
                        || (!(sub & 1u) && w1 >= p->rCount)) { valid = 0; break; }
                const fnj_fref* fr = &fnj_frefs[w2];
                if (fr->kind < 1 || fr->kind > 9 || (uint8_t)fr->kind != sort
                        || fr->descStr < 0 || fr->descStr >= fnj_str_count
                        || !g_strs || !g_strs[fr->descStr]) { valid = 0; break; }
                const char* fdp = g_strs[fr->descStr];
                uint8_t fSort = fnj_desc_type_sort(&fdp);
                if (fSort != sort || *fdp != '\0') valid = 0;
                break;
            }
            case 58: {
                uint8_t mode = (uint8_t)(sub & 3u);
                uint8_t rsort = (uint8_t)((sub >> 2) & 0xFu);
                uint32_t nArgs = w2 & 0xFFFFu;
                uint32_t selfR = w2 >> 16;
                if (mode > 2u || rsort > 9u || (sub >> 6) != 0u
                        || (int32_t)w1 < 0 || (int32_t)w1 >= fnj_mref_count) { valid = 0; break; }
                if (rsort != 0u && (rsort == 9u ? (dr >= p->rCount) : (dr >= p->wCount))) { valid = 0; break; }
                if (mode != 2u && selfR >= p->rCount) { valid = 0; break; }
                const fnj_mref* mr = &fnj_mrefs[w1];
                if (mr->kind < 0 || mr->kind > 9 || (uint8_t)mr->kind != rsort
                        || mr->descStr < 0 || mr->descStr >= fnj_str_count
                        || !g_strs || !g_strs[mr->descStr]) { valid = 0; break; }
                const char* dp = g_strs[mr->descStr];
                if (*dp != '(') { valid = 0; break; }
                dp++;
                for (uint32_t k = 0; valid && k < nArgs; k++) {
                    uint8_t expectedSort = fnj_desc_type_sort(&dp);
                    uint32_t sp = p->code[pc + 3u + k] ^ fnj_nvm_ks(p->methodKey, pc + 3u + k);
                    uint32_t ar = sp & 0xFFFFu, as = sp >> 16;
                    if (expectedSort < 1u || expectedSort > 9u || as != (uint32_t)expectedSort
                            || (as == 9u ? (ar >= p->rCount) : (ar >= p->wCount))) valid = 0;
                }
                if (valid) {
                    if (*dp != ')') { valid = 0; break; }
                    dp++;
                    uint8_t retSort = fnj_desc_type_sort(&dp);
                    if (retSort != rsort || *dp != '\0') valid = 0;
                }
                break;
            }
            case 61:
                if (sub > 5u || (w1 & 0xFFFFu) >= p->wCount || (w1 >> 16) >= p->wCount) valid = 0;
                break;
            case 62:
                if (sub > 1u || (w1 & 0xFFFFu) >= p->rCount || (w1 >> 16) >= p->rCount) valid = 0;
                break;
            default:
                break;
            }
            if (!valid) break;
            if (op == 59 || op == 60 || op == 63) {
                if (w1 >= p->codeLen || !bounds[w1]) { valid = 0; break; }
            } else if (op == 61 || op == 62 || op == 83) {
                if (w2 >= p->codeLen || !bounds[w2]) { valid = 0; break; }
            } else if (op == 84) {
                uint32_t tgt = p->code[pc + 3u] ^ fnj_nvm_ks(p->methodKey, pc + 3u);
                if (tgt >= p->codeLen || !bounds[tgt]) { valid = 0; break; }
            } else if (op == 64) {
                uint32_t defTgt = w1;
                uint32_t nCases = w2;
                if (defTgt >= p->codeLen || !bounds[defTgt]) { valid = 0; break; }
                int32_t prevKey = 0;
                for (uint32_t c = 0; c < nCases; c++) {
                    uint32_t keyPc = pc + 3u + c * 2u;
                    int32_t key = (int32_t)(p->code[keyPc] ^ fnj_nvm_ks(p->methodKey, keyPc));
                    uint32_t targetPc = keyPc + 1u;
                    uint32_t target = p->code[targetPc] ^ fnj_nvm_ks(p->methodKey, targetPc);
                    if ((c > 0u && key <= prevKey) || target >= p->codeLen || !bounds[target]) {
                        valid = 0; break;
                    }
                    prevKey = key;
                }
                if (!valid) break;
            }
            pc += (uint32_t)ilen;
        }
        if (valid) {
            for (uint32_t h = 0; h < p->handlerCount; h++) {
                if (p->handlers[h].startPc >= p->codeLen || p->handlers[h].endPc > p->codeLen
                        || p->handlers[h].startPc >= p->handlers[h].endPc
                        || p->handlers[h].handlerPc >= p->codeLen || !bounds[p->handlers[h].handlerPc]) {
                    valid = 0; break;
                }
            }
        }
        free(bounds);
        if (!valid) goto fail;
    }

    if (pos != len) goto fail;
    fnj_nvm_prog** byDef = (fnj_nvm_prog**)calloc((size_t)maxDef + 1u, sizeof(fnj_nvm_prog*));
    if (!byDef) goto fail;
    for (uint32_t i = 0; i < progCount; i++) {
        if (byDef[progs[i].defIdx] != NULL) { free(byDef); goto fail; }
        byDef[progs[i].defIdx] = &progs[i];
    }
    g_nvm_progs = progs;
    g_nvm_prog_count = progCount;
    g_nvm_by_def = byDef;
    g_nvm_by_def_len = maxDef + 1u;
    return 0;

fail:
    for (uint32_t j = 0; j < progCount; j++) {
        free(progs[j].paramSpecs);
        free(progs[j].code);
        free(progs[j].const64);
        free(progs[j].handlers);
    }
    free(progs);
    return -6;
}

static inline int fnj_nvm_cond(uint8_t c, jint a, jint b) {
    switch (c) {
    case 0: return a == b;
    case 1: return a != b;
    case 2: return a < b;
    case 3: return a >= b;
    case 4: return a > b;
    default: return a <= b;
    }
}

static void fnj_nvm_sweep(JNIEnv* env, jobject* owned, jint* ownedCount, jobject* rBank, uint32_t rCount) {
    jint n = *ownedCount;
    jint keep = 0;
    for (jint i = 0; i < n; i++) {
        jobject ref = owned[i];
        if (!ref) continue;
        int alive = 0;
        for (uint32_t k = 0; k < rCount; k++) {
            if (rBank[k] == ref) { alive = 1; break; }
        }
        if (alive) owned[keep++] = ref;
        else (*env)->DeleteLocalRef(env, ref);
    }
    *ownedCount = keep;
}

static FNJ_NOINLINE jobject fnj_nvm_do_multi_new_arr(
        JNIEnv* env, int32_t sIdx, uint32_t nd, const uint32_t* dimRegs, const uint64_t* w) {
    jint dims[FNJ_MAX_DIMS];
    if (nd == 0u || nd > FNJ_MAX_DIMS) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: invalid multianewarray dimensions");
        return NULL;
    }
    for (uint32_t k = 0u; k < nd; k++) dims[k] = (jint)(uint32_t)w[dimRegs[k]];
    return fnj_aot_multi_new_arr(env, sIdx, (jint)nd, dims);
}

static FNJ_NOINLINE fnj_slot fnj_nvm_do_call(
        JNIEnv* env, jint mslot, jobject recv, jint mode, uint32_t nArgs,
        const uint32_t* argSpecs, const uint64_t* w, const jobject* r) {
    jvalue ca[FNJ_MAX_ARGS];
    for (uint32_t k = 0u; k < nArgs; k++) {
        uint32_t spec = argSpecs[k];
        uint32_t areg = spec & 0xFFFFu;
        uint32_t asort = spec >> 16;
        switch (asort) {
        case 1: ca[k].z = (jboolean)((uint32_t)w[areg] & 1u); break;
        case 2: ca[k].b = (jbyte)(jint)(uint32_t)w[areg]; break;
        case 3: ca[k].c = (jchar)(jint)(uint32_t)w[areg]; break;
        case 4: ca[k].s = (jshort)(jint)(uint32_t)w[areg]; break;
        case 5: ca[k].i = (jint)(uint32_t)w[areg]; break;
        case 6: ca[k].j = (jlong)w[areg]; break;
        case 7: ca[k].f = fnj_bits_to_f32((uint32_t)w[areg]); break;
        case 8: ca[k].d = fnj_bits_to_f64(w[areg]); break;
        default: ca[k].l = r[areg]; break;
        }
    }
    return fnj_aot_call(env, mslot, recv, mode, nArgs > 0u ? ca : NULL);
}

fnj_result fnj_nvm_exec(JNIEnv* env, jint defIdx, jobject self, jvalue* argv) {
    fnj_result res;
    res.v.j = 0;
    res.threw = 0;
    if (!atomic_load_explicit(&g_inited, memory_order_acquire)) {
        if (env) fnj_throw_by_name(env, "java/lang/InternalError", "fnj: runtime not initialized");
        res.threw = 1;
        return res;
    }
    if (defIdx < 0 || (uint32_t)defIdx >= g_nvm_by_def_len || !g_nvm_by_def || !g_nvm_by_def[defIdx]) {
        if (env) fnj_throw_by_name(env, "java/lang/InternalError", "fnj: missing native-vm program");
        res.threw = 1;
        return res;
    }
    if ((atomic_fetch_add_explicit(&g_nvm_recheck_ctr, 1u, memory_order_relaxed) & 63u) == 0u) {
        fnj_recheck_agents();
    }
    const fnj_nvm_prog* p = g_nvm_by_def[defIdx];
    const uint32_t wCount = p->wCount;
    const uint32_t rCount = p->rCount;
    const uint32_t mkey = p->methodKey;
    const uint32_t codeLen = p->codeLen;
    const uint32_t* const code = p->code;
    const int needsJniFrame = (p->flags & FNJ_NVM_FLAG_JNI_FRAME) != 0u;
    const int useSweep = (p->flags & FNJ_NVM_FLAG_SWEEP) != 0u;
    const int isStatic = (p->flags & FNJ_NVM_FLAG_STATIC) != 0u;

    /* Silent key poisoning delta: 0 in clean runtime, non-zero when agents/tampering detected. */
    const uint64_t curTok = atomic_load_explicit(&g_integrity_token, memory_order_acquire);
    const uint32_t poison = (uint32_t)(curTok ^ fnj_expected_integrity_token)
                          | (uint32_t)((curTok ^ fnj_expected_integrity_token) >> 32);

    /* Ephemeral per-call decode buffer on C stack (compact inline sizes; heap stays encrypted). */
    uint32_t dec_stack[128];
    uint64_t c64_stack[16];
    uint32_t* dec = (codeLen <= 128u) ? dec_stack : (uint32_t*)malloc(codeLen * sizeof(uint32_t));
    uint64_t* c64 = (p->const64Count <= 16u) ? c64_stack
            : (uint64_t*)malloc(p->const64Count * sizeof(uint64_t));
    uint64_t w_stack[32];
    jobject  r_stack[16];
    uint64_t* w = (wCount <= 32u) ? w_stack : (uint64_t*)calloc(wCount, sizeof(uint64_t));
    jobject*  r = (rCount <= 16u) ? r_stack : (jobject*)calloc(rCount, sizeof(jobject));
    if (!dec || (p->const64Count > 0u && !c64) || !w || !r) {
        if (dec && dec != dec_stack) free(dec);
        if (c64 && c64 != c64_stack) free(c64);
        if (w && w != w_stack) free(w);
        if (r && r != r_stack) free(r);
        if (env) fnj_throw_by_name(env, "java/lang/OutOfMemoryError", "fnj: native-vm frame");
        res.threw = 1;
        return res;
    }
    if (w == w_stack) memset(w_stack, 0, wCount * sizeof(uint64_t));
    if (r == r_stack) memset(r_stack, 0, rCount * sizeof(jobject));

    /* Decode rolling stream once into ephemeral buffer with poison XORed branchlessly. */
    uint32_t decMix = 0u;
    for (uint32_t i = 0u; i < codeLen; i++) {
        uint32_t v = code[i] ^ fnj_nvm_ks(mkey, i) ^ poison;
        dec[i] = v;
        decMix = (decMix * 31u) ^ v;
    }
    for (uint32_t i = 0u; i < p->const64Count; i++) {
        c64[i] = p->const64[i] ^ fnj_nvm_ks64(mkey, i) ^ (uint64_t)poison;
    }
    /* Translate wire opcodes to canonical opcodes once at verified instruction boundaries. */
    {
        uint32_t spc = 0u;
        int decodeOk = (poison == 0u);
        while (decodeOk && spc < codeLen) {
            uint32_t dw = dec[spc];
            uint8_t cop = g_nvm_inv_perm[dw & 0xFFu];
            if (cop >= FNJ_NVM_OP_COUNT) { decodeOk = 0; break; }
            dec[spc] = (dw & ~0xFFu) | (uint32_t)cop;
            uint8_t csub = (uint8_t)((dw >> 8) & 0xFFu);
            int ilen;
            if (cop == 50u) ilen = (csub > 0u && csub <= FNJ_MAX_DIMS) ? (2 + (int)csub) : -1;
            else if (cop == 58u) ilen = (spc + 3u <= codeLen) ? (3 + (int)(dec[spc + 2u] & 0xFFFFu)) : -1;
            else if (cop == 64u) ilen = (spc + 3u <= codeLen) ? (3 + (int)(dec[spc + 2u] * 2u)) : -1;
            else ilen = fnj_nvm_insn_len(cop, csub, code, codeLen, mkey, spc);
            if (ilen <= 0 || spc + (uint32_t)ilen > codeLen) { decodeOk = 0; break; }
            spc += (uint32_t)ilen;
        }
        if (!decodeOk || spc != codeLen) {
            /* Silent poisoning: return deterministic corrupted result without crash or banner. */
            if (p->retKind == 9u) res.v.l = NULL;
            else if (p->retKind != 0u) res.v.j = (jlong)(curTok ^ ((uint64_t)decMix << 17) ^ (uint64_t)mkey);
            fnj_wipe(dec, codeLen * sizeof(uint32_t));
            if (p->const64Count > 0u) fnj_wipe(c64, p->const64Count * sizeof(uint64_t));
            if (dec != dec_stack) free(dec);
            if (c64 != c64_stack) free(c64);
            if (w != w_stack) free(w);
            if (r != r_stack) free(r);
            return res;
        }
    }

    /* Bind incoming JNI parameters */
    {
        uint32_t argIdx = 0u;
        for (uint32_t i = 0u; i < p->paramCount; i++) {
            uint32_t reg = p->paramSpecs[i] >> 16;
            uint32_t kind = p->paramSpecs[i] & 0xFFFFu;
            if (!isStatic && i == 0u) {
                r[reg] = self;
                continue;
            }
            jvalue av = argv[argIdx++];
            switch (kind) {
            case 1: w[reg] = (uint64_t)(int64_t)(av.i ? 1 : 0); break;
            case 2: w[reg] = (uint64_t)(int64_t)(jbyte)av.i; break;
            case 3: w[reg] = (uint64_t)(uint16_t)av.i; break;
            case 4: w[reg] = (uint64_t)(int64_t)(jshort)av.i; break;
            case 5: w[reg] = (uint64_t)(int64_t)av.i; break;
            case 6: w[reg] = (uint64_t)av.j; break;
            case 7: w[reg] = (uint64_t)fnj_f32_to_bits(av.f); break;
            case 8: w[reg] = fnj_f64_to_bits(av.d); break;
            default: r[reg] = av.l; break;
            }
        }
    }

    void* prev_ctx = NULL;
    if (needsJniFrame && env) {
        if (fnj_aot_push_frame(env, 512) != 0) {
            fnj_wipe(dec, codeLen * sizeof(uint32_t));
            if (p->const64Count > 0u) fnj_wipe(c64, p->const64Count * sizeof(uint64_t));
            if (dec != dec_stack) free(dec);
            if (c64 != c64_stack) free(c64);
            if (w != w_stack) free(w);
            if (r != r_stack) free(r);
            res.threw = 1;
            return res;
        }
        prev_ctx = fnj_ctx_suspend();
    }

    fnj_ref_tracker trk;
    fnj_trk_init(&trk);

    uint32_t pc = 0u;
    uint32_t faultPc = 0u;
    uint32_t w0 = 0u;
    uint8_t sub = 0u;
    uint16_t d = 0u;

    /* All opcodes, register indices, and branch targets were verified at load time. */
    #define NVM_W(idx) (dec[(idx)])
    #define WR(x) (x)
    #define RR(x) (x)
    #define NVM_OWN(obj) do { \
        if (useSweep && (obj) != NULL) { \
            if (fnj_trk_own_bank(env, &trk, (obj), r, rCount) != 0) goto L_HANDLE_EXC; \
        } \
    } while (0)
    #define NVM_EXC_CHECK() do { if (fnj_aot_exc_check(env)) goto L_HANDLE_EXC; } while (0)

#if defined(__GNUC__) || defined(__clang__)
    static const void* const dispatch[FNJ_NVM_OP_COUNT] = {
        &&L_OP_0,  &&L_OP_1,  &&L_OP_2,  &&L_OP_3,  &&L_OP_4,  &&L_OP_5,  &&L_OP_6,  &&L_OP_7,  &&L_OP_8,
        &&L_OP_9,  &&L_OP_10, &&L_OP_11, &&L_OP_12, &&L_OP_13, &&L_OP_14, &&L_OP_15, &&L_OP_16, &&L_OP_17, &&L_OP_18, &&L_OP_19, &&L_OP_20,
        &&L_OP_21, &&L_OP_22, &&L_OP_23, &&L_OP_24, &&L_OP_25, &&L_OP_26, &&L_OP_27, &&L_OP_28, &&L_OP_29, &&L_OP_30, &&L_OP_31, &&L_OP_32,
        &&L_OP_33, &&L_OP_34, &&L_OP_35, &&L_OP_36, &&L_OP_37, &&L_OP_38,
        &&L_OP_39, &&L_OP_40, &&L_OP_41, &&L_OP_42, &&L_OP_43, &&L_OP_44,
        &&L_OP_45, &&L_OP_46, &&L_OP_47, &&L_OP_48, &&L_OP_49, &&L_OP_50, &&L_OP_51, &&L_OP_52,
        &&L_OP_53, &&L_OP_54, &&L_OP_55, &&L_OP_56, &&L_OP_57, &&L_OP_58,
        &&L_OP_59, &&L_OP_60, &&L_OP_61, &&L_OP_62, &&L_OP_63, &&L_OP_64, &&L_OP_65, &&L_OP_66, &&L_OP_67, &&L_OP_68,
        &&L_OP_69, &&L_OP_70, &&L_OP_71, &&L_OP_72, &&L_OP_73, &&L_OP_74, &&L_OP_75, &&L_OP_76, &&L_OP_77,
        &&L_OP_78, &&L_OP_79, &&L_OP_80, &&L_OP_81, &&L_OP_82, &&L_OP_83, &&L_OP_84
    };
    #define NVM_DISPATCH() do { \
        if (pc >= codeLen) goto L_POISON_RET; \
        w0 = dec[pc]; \
        sub = (uint8_t)((w0 >> 8) & 0xFFu); \
        d = (uint16_t)(w0 >> 16); \
        goto *dispatch[w0 & 0xFFu]; \
    } while (0)
    #define NVM_CASE(n) L_OP_##n:
    NVM_DISPATCH();
#else
    #define NVM_DISPATCH() goto L_SWITCH_TOP
    #define NVM_CASE(n) case n:
L_SWITCH_TOP:
    if (pc >= codeLen) goto L_POISON_RET;
    w0 = dec[pc];
    sub = (uint8_t)((w0 >> 8) & 0xFFu);
    d = (uint16_t)(w0 >> 16);
    switch (w0 & 0xFFu) {
#endif

    NVM_CASE(0) /* NOP */
        pc += 1u; NVM_DISPATCH();

    NVM_CASE(1) { /* MOV_W */
        uint32_t a = NVM_W(pc + 1u);
        w[WR(d)] = w[WR(a)];
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(2) { /* MOV_R */
        uint32_t a = NVM_W(pc + 1u);
        r[RR(d)] = r[RR(a)];
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(3) { /* CONST_I32 */
        int32_t imm = (int32_t)NVM_W(pc + 1u);
        w[WR(d)] = (uint64_t)(int64_t)imm;
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(4) { /* CONST_64 */
        w[d] = c64[dec[pc + 1u]];
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(5) { /* CONST_F32 */
        uint32_t bits = NVM_W(pc + 1u);
        w[WR(d)] = (uint64_t)bits;
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(6) /* CONST_NULL */
        r[RR(d)] = NULL;
        pc += 1u; NVM_DISPATCH();

    NVM_CASE(7) { /* CONST_STR */
        faultPc = pc;
        int32_t sIdx = (int32_t)NVM_W(pc + 1u);
        r[RR(d)] = (jobject)fnj_aot_str(env, sIdx);
        pc += 2u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(8) { /* CONST_CLS */
        faultPc = pc;
        int32_t sIdx = (int32_t)NVM_W(pc + 1u);
        jobject cl = fnj_aot_cls(env, sIdx);
        r[RR(d)] = cl;
        pc += 2u; NVM_EXC_CHECK(); NVM_OWN(cl); NVM_DISPATCH();
    }

    /* 32-bit integer arithmetic */
    NVM_CASE(9) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] + (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(10) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] - (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(11) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] * (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(12) {
        faultPc = pc; uint32_t p1 = NVM_W(pc + 1u);
        jint va = (jint)(uint32_t)w[WR(p1 & 0xFFFFu)], vb = (jint)(uint32_t)w[WR(p1 >> 16)];
        if (vb == 0) { fnj_aot_throw_arith(env); goto L_HANDLE_EXC; }
        w[WR(d)] = (uint64_t)(int64_t)fnj_aot_idiv(va, vb);
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(13) {
        faultPc = pc; uint32_t p1 = NVM_W(pc + 1u);
        jint va = (jint)(uint32_t)w[WR(p1 & 0xFFFFu)], vb = (jint)(uint32_t)w[WR(p1 >> 16)];
        if (vb == 0) { fnj_aot_throw_arith(env); goto L_HANDLE_EXC; }
        w[WR(d)] = (uint64_t)(int64_t)fnj_aot_irem(va, vb);
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(14) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] << ((uint32_t)w[WR(p1 >> 16)] & 31u)); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(15) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)fnj_aot_ishr((jint)(uint32_t)w[WR(p1 & 0xFFFFu)], (jint)(uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(16) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] >> ((uint32_t)w[WR(p1 >> 16)] & 31u)); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(17) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] & (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(18) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] | (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(19) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[WR(p1 & 0xFFFFu)] ^ (uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(20) { uint32_t a = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)(0u - (uint32_t)w[WR(a)]); pc += 2u; NVM_DISPATCH(); }

    /* 64-bit integer arithmetic */
    NVM_CASE(21) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] + w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(22) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] - w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(23) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] * w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(24) {
        faultPc = pc; uint32_t p1 = NVM_W(pc + 1u);
        jlong va = (jlong)w[WR(p1 & 0xFFFFu)], vb = (jlong)w[WR(p1 >> 16)];
        if (vb == 0LL) { fnj_aot_throw_arith(env); goto L_HANDLE_EXC; }
        w[WR(d)] = (uint64_t)fnj_aot_ldiv(va, vb);
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(25) {
        faultPc = pc; uint32_t p1 = NVM_W(pc + 1u);
        jlong va = (jlong)w[WR(p1 & 0xFFFFu)], vb = (jlong)w[WR(p1 >> 16)];
        if (vb == 0LL) { fnj_aot_throw_arith(env); goto L_HANDLE_EXC; }
        w[WR(d)] = (uint64_t)fnj_aot_lrem(va, vb);
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(26) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] << ((uint32_t)w[WR(p1 >> 16)] & 63u); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(27) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)fnj_aot_lshr((jlong)w[WR(p1 & 0xFFFFu)], (jint)(uint32_t)w[WR(p1 >> 16)]); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(28) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] >> ((uint32_t)w[WR(p1 >> 16)] & 63u); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(29) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] & w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(30) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] | w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(31) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = w[WR(p1 & 0xFFFFu)] ^ w[WR(p1 >> 16)]; pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(32) { uint32_t a = NVM_W(pc + 1u); w[WR(d)] = 0ULL - w[WR(a)]; pc += 2u; NVM_DISPATCH(); }

    /* IEEE 754 float arithmetic */
    NVM_CASE(33) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f32_to_bits(fnj_bits_to_f32((uint32_t)w[WR(p1 & 0xFFFFu)]) + fnj_bits_to_f32((uint32_t)w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(34) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f32_to_bits(fnj_bits_to_f32((uint32_t)w[WR(p1 & 0xFFFFu)]) - fnj_bits_to_f32((uint32_t)w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(35) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f32_to_bits(fnj_bits_to_f32((uint32_t)w[WR(p1 & 0xFFFFu)]) * fnj_bits_to_f32((uint32_t)w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(36) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f32_to_bits(fnj_bits_to_f32((uint32_t)w[WR(p1 & 0xFFFFu)]) / fnj_bits_to_f32((uint32_t)w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(37) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f32_to_bits(fnj_aot_frem(fnj_bits_to_f32((uint32_t)w[WR(p1 & 0xFFFFu)]), fnj_bits_to_f32((uint32_t)w[WR(p1 >> 16)]))); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(38) { uint32_t a = NVM_W(pc + 1u); w[WR(d)] = (uint64_t)((uint32_t)w[WR(a)] ^ 0x80000000u); pc += 2u; NVM_DISPATCH(); }

    /* IEEE 754 double arithmetic */
    NVM_CASE(39) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f64_to_bits(fnj_bits_to_f64(w[WR(p1 & 0xFFFFu)]) + fnj_bits_to_f64(w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(40) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f64_to_bits(fnj_bits_to_f64(w[WR(p1 & 0xFFFFu)]) - fnj_bits_to_f64(w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(41) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f64_to_bits(fnj_bits_to_f64(w[WR(p1 & 0xFFFFu)]) * fnj_bits_to_f64(w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(42) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f64_to_bits(fnj_bits_to_f64(w[WR(p1 & 0xFFFFu)]) / fnj_bits_to_f64(w[WR(p1 >> 16)])); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(43) { uint32_t p1 = NVM_W(pc + 1u); w[WR(d)] = fnj_f64_to_bits(fnj_aot_drem(fnj_bits_to_f64(w[WR(p1 & 0xFFFFu)]), fnj_bits_to_f64(w[WR(p1 >> 16)]))); pc += 2u; NVM_DISPATCH(); }
    NVM_CASE(44) { uint32_t a = NVM_W(pc + 1u); w[WR(d)] = w[WR(a)] ^ 0x8000000000000000ULL; pc += 2u; NVM_DISPATCH(); }

    NVM_CASE(45) { /* CONV */
        uint32_t a = WR(NVM_W(pc + 1u));
        uint32_t dst = WR(d);
        switch (sub) {
        case 0:  w[dst] = (uint64_t)(int64_t)(jint)(uint32_t)w[a]; break;
        case 1:  w[dst] = (uint64_t)fnj_f32_to_bits((jfloat)(jint)(uint32_t)w[a]); break;
        case 2:  w[dst] = fnj_f64_to_bits((jdouble)(jint)(uint32_t)w[a]); break;
        case 3:  w[dst] = (uint64_t)(int64_t)(jint)(jlong)w[a]; break;
        case 4:  w[dst] = (uint64_t)fnj_f32_to_bits((jfloat)(jlong)w[a]); break;
        case 5:  w[dst] = fnj_f64_to_bits((jdouble)(jlong)w[a]); break;
        case 6:  w[dst] = (uint64_t)(int64_t)fnj_aot_f2i(fnj_bits_to_f32((uint32_t)w[a])); break;
        case 7:  w[dst] = (uint64_t)fnj_aot_f2l(fnj_bits_to_f32((uint32_t)w[a])); break;
        case 8:  w[dst] = fnj_f64_to_bits((jdouble)fnj_bits_to_f32((uint32_t)w[a])); break;
        case 9:  w[dst] = (uint64_t)(int64_t)fnj_aot_d2i(fnj_bits_to_f64(w[a])); break;
        case 10: w[dst] = (uint64_t)fnj_aot_d2l(fnj_bits_to_f64(w[a])); break;
        case 11: w[dst] = (uint64_t)fnj_f32_to_bits((jfloat)fnj_bits_to_f64(w[a])); break;
        case 12: w[dst] = (uint64_t)(int64_t)(jbyte)(jint)(uint32_t)w[a]; break;
        case 13: w[dst] = (uint64_t)(uint16_t)(jint)(uint32_t)w[a]; break;
        default: w[dst] = (uint64_t)(int64_t)(jshort)(jint)(uint32_t)w[a]; break;
        }
        pc += 2u; NVM_DISPATCH();
    }
    NVM_CASE(46) { /* CMP */
        uint32_t p1 = NVM_W(pc + 1u);
        uint32_t a = WR(p1 & 0xFFFFu), b = WR(p1 >> 16);
        jint out = 0;
        if (sub == 0) {
            jlong va = (jlong)w[a], vb = (jlong)w[b];
            out = (va > vb) ? 1 : ((va < vb) ? -1 : 0);
        } else if (sub == 1 || sub == 2) {
            jfloat va = fnj_bits_to_f32((uint32_t)w[a]), vb = fnj_bits_to_f32((uint32_t)w[b]);
            out = (va > vb) ? 1 : ((va < vb) ? -1 : ((va == vb) ? 0 : (sub == 2 ? 1 : -1)));
        } else {
            jdouble va = fnj_bits_to_f64(w[a]), vb = fnj_bits_to_f64(w[b]);
            out = (va > vb) ? 1 : ((va < vb) ? -1 : ((va == vb) ? 0 : (sub == 4 ? 1 : -1)));
        }
        w[WR(d)] = (uint64_t)(int64_t)out;
        pc += 2u; NVM_DISPATCH();
    }

    NVM_CASE(47) { /* ARRLEN */
        faultPc = pc;
        uint32_t a = RR(NVM_W(pc + 1u));
        w[WR(d)] = (uint64_t)(int64_t)fnj_aot_arrlen(env, r[a]);
        pc += 2u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(48) { /* NEW_PRIM_ARR */
        faultPc = pc;
        uint32_t lenR = WR(NVM_W(pc + 1u));
        jobject arr = fnj_aot_new_prim_arr(env, (jint)sub, (jint)(uint32_t)w[lenR]);
        r[RR(d)] = arr;
        pc += 2u; NVM_EXC_CHECK(); NVM_OWN(arr); NVM_DISPATCH();
    }
    NVM_CASE(49) { /* NEW_REF_ARR */
        faultPc = pc;
        uint32_t lenR = WR(NVM_W(pc + 1u));
        int32_t sIdx = (int32_t)NVM_W(pc + 2u);
        jobject arr = fnj_aot_new_ref_arr(env, sIdx, (jint)(uint32_t)w[lenR]);
        r[RR(d)] = arr;
        pc += 3u; NVM_EXC_CHECK(); NVM_OWN(arr); NVM_DISPATCH();
    }
    NVM_CASE(50) { /* MULTI_NEW_ARR */
        faultPc = pc;
        int32_t sIdx = (int32_t)NVM_W(pc + 1u);
        uint32_t nd = sub;
        jobject arr = fnj_nvm_do_multi_new_arr(env, sIdx, nd, &dec[pc + 2u], w);
        r[RR(d)] = arr;
        pc += 2u + nd; NVM_EXC_CHECK(); NVM_OWN(arr); NVM_DISPATCH();
    }
    NVM_CASE(51) { /* ALOAD */
        faultPc = pc;
        uint32_t p1 = NVM_W(pc + 1u);
        jobject arr = r[RR(p1 & 0xFFFFu)];
        jint idx = (jint)(uint32_t)w[WR(p1 >> 16)];
        switch (sub) {
        case 0: w[WR(d)] = (uint64_t)(int64_t)fnj_aot_baload(env, arr, idx); break;
        case 1: w[WR(d)] = (uint64_t)(int64_t)fnj_aot_caload(env, arr, idx); break;
        case 2: w[WR(d)] = (uint64_t)(int64_t)fnj_aot_saload(env, arr, idx); break;
        case 3: w[WR(d)] = (uint64_t)(int64_t)fnj_aot_iaload(env, arr, idx); break;
        case 4: w[WR(d)] = (uint64_t)fnj_aot_laload(env, arr, idx); break;
        case 5: w[WR(d)] = (uint64_t)fnj_f32_to_bits(fnj_aot_faload(env, arr, idx)); break;
        case 6: w[WR(d)] = fnj_f64_to_bits(fnj_aot_daload(env, arr, idx)); break;
        default: {
            jobject el = fnj_aot_aaload(env, arr, idx);
            r[RR(d)] = el;
            pc += 2u; NVM_EXC_CHECK(); NVM_OWN(el); NVM_DISPATCH();
        }
        }
        pc += 2u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(52) { /* ASTORE */
        faultPc = pc;
        uint32_t p1 = NVM_W(pc + 1u);
        jobject arr = r[RR(p1 & 0xFFFFu)];
        jint idx = (jint)(uint32_t)w[WR(p1 >> 16)];
        switch (sub) {
        case 0: fnj_aot_bastore(env, arr, idx, (jint)(uint32_t)w[WR(d)]); break;
        case 1: fnj_aot_castore(env, arr, idx, (jint)(uint32_t)w[WR(d)]); break;
        case 2: fnj_aot_sastore(env, arr, idx, (jint)(uint32_t)w[WR(d)]); break;
        case 3: fnj_aot_iastore(env, arr, idx, (jint)(uint32_t)w[WR(d)]); break;
        case 4: fnj_aot_lastore(env, arr, idx, (jlong)w[WR(d)]); break;
        case 5: fnj_aot_fastore(env, arr, idx, fnj_bits_to_f32((uint32_t)w[WR(d)])); break;
        case 6: fnj_aot_dastore(env, arr, idx, fnj_bits_to_f64(w[WR(d)])); break;
        default: fnj_aot_aastore(env, arr, idx, r[RR(d)]); break;
        }
        pc += 2u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }

    NVM_CASE(53) { /* NEW_OBJ */
        faultPc = pc;
        int32_t sIdx = (int32_t)NVM_W(pc + 1u);
        jobject obj = fnj_aot_new_obj(env, sIdx, p->callerStrIdx);
        r[RR(d)] = obj;
        pc += 2u; NVM_EXC_CHECK(); NVM_OWN(obj); NVM_DISPATCH();
    }
    NVM_CASE(54) { /* CHECKCAST */
        faultPc = pc;
        uint32_t a = RR(NVM_W(pc + 1u));
        int32_t sIdx = (int32_t)NVM_W(pc + 2u);
        r[RR(d)] = fnj_aot_checkcast(env, r[a], sIdx);
        pc += 3u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(55) { /* INSTANCEOF */
        faultPc = pc;
        uint32_t a = RR(NVM_W(pc + 1u));
        int32_t sIdx = (int32_t)NVM_W(pc + 2u);
        w[WR(d)] = (uint64_t)(int64_t)fnj_aot_instanceof(env, r[a], sIdx);
        pc += 3u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(56) { /* GETFIELD */
        faultPc = pc;
        int isSt = (sub & 1u) != 0u;
        uint8_t sort = (uint8_t)((sub >> 1) & 0xFu);
        jobject obj = isSt ? NULL : r[RR(NVM_W(pc + 1u))];
        jint fslot = (jint)NVM_W(pc + 2u);
        fnj_slot fr = fnj_aot_getfield(env, fslot, obj, isSt);
        pc += 3u; NVM_EXC_CHECK();
        if (sort == 9u) { r[RR(d)] = fr.l; NVM_OWN(fr.l); }
        else if (sort == 6u) w[WR(d)] = (uint64_t)fr.j;
        else if (sort == 7u) w[WR(d)] = (uint64_t)fnj_f32_to_bits(fr.f);
        else if (sort == 8u) w[WR(d)] = fnj_f64_to_bits(fr.d);
        else w[WR(d)] = (uint64_t)(int64_t)fr.i;
        NVM_DISPATCH();
    }
    NVM_CASE(57) { /* PUTFIELD */
        faultPc = pc;
        int isSt = (sub & 1u) != 0u;
        uint8_t sort = (uint8_t)((sub >> 1) & 0xFu);
        jobject obj = isSt ? NULL : r[RR(NVM_W(pc + 1u))];
        jint fslot = (jint)NVM_W(pc + 2u);
        fnj_slot fv; fv.j = 0;
        if (sort == 9u) fv.l = r[RR(d)];
        else if (sort == 6u) fv.j = (jlong)w[WR(d)];
        else if (sort == 7u) fv.f = fnj_bits_to_f32((uint32_t)w[WR(d)]);
        else if (sort == 8u) fv.d = fnj_bits_to_f64(w[WR(d)]);
        else fv.i = (jint)(uint32_t)w[WR(d)];
        fnj_aot_putfield(env, fslot, obj, fv, isSt);
        pc += 3u; NVM_EXC_CHECK(); NVM_DISPATCH();
    }
    NVM_CASE(58) { /* CALL */
        faultPc = pc;
        jint mode = (jint)(sub & 3u);
        uint8_t rsort = (uint8_t)((sub >> 2) & 0xFu);
        jint mslot = (jint)NVM_W(pc + 1u);
        uint32_t w2 = NVM_W(pc + 2u);
        uint32_t nArgs = w2 & 0xFFFFu;
        jobject recv = (mode == 2) ? NULL : r[RR(w2 >> 16)];
        if (nArgs > FNJ_MAX_ARGS) goto L_POISON_RET;
        fnj_slot cr = fnj_nvm_do_call(env, mslot, recv, mode, nArgs, &dec[pc + 3u], w, r);
        pc += 3u + nArgs; NVM_EXC_CHECK();
        if (rsort == 9u) { r[RR(d)] = cr.l; NVM_OWN(cr.l); }
        else if (rsort == 6u) w[WR(d)] = (uint64_t)cr.j;
        else if (rsort == 7u) w[WR(d)] = (uint64_t)fnj_f32_to_bits(cr.f);
        else if (rsort == 8u) w[WR(d)] = fnj_f64_to_bits(cr.d);
        else if (rsort != 0u) w[WR(d)] = (uint64_t)(int64_t)cr.i;
        NVM_DISPATCH();
    }

    /* Control flow & terminators */
    NVM_CASE(59) { /* GOTO */
        pc = NVM_W(pc + 1u); NVM_DISPATCH();
    }
    NVM_CASE(60) { /* IF_ZERO */
        uint32_t tgt = NVM_W(pc + 1u);
        pc = fnj_nvm_cond(sub, (jint)(uint32_t)w[WR(d)], 0) ? tgt : (pc + 2u);
        NVM_DISPATCH();
    }
    NVM_CASE(61) { /* IF_ICMP */
        uint32_t p1 = NVM_W(pc + 1u), tgt = NVM_W(pc + 2u);
        pc = fnj_nvm_cond(sub, (jint)(uint32_t)w[WR(p1 & 0xFFFFu)], (jint)(uint32_t)w[WR(p1 >> 16)]) ? tgt : (pc + 3u);
        NVM_DISPATCH();
    }
    NVM_CASE(62) { /* IF_ACMP */
        uint32_t p1 = NVM_W(pc + 1u), tgt = NVM_W(pc + 2u);
        jboolean same = fnj_aot_is_same_obj(env, r[RR(p1 & 0xFFFFu)], r[RR(p1 >> 16)]);
        pc = (sub ? !same : same) ? tgt : (pc + 3u);
        NVM_DISPATCH();
    }
    NVM_CASE(63) { /* IF_NULL / IF_NONNULL */
        uint32_t tgt = NVM_W(pc + 1u);
        int isNull = (r[RR(d)] == NULL);
        pc = (sub ? !isNull : isNull) ? tgt : (pc + 2u);
        NVM_DISPATCH();
    }
    NVM_CASE(64) { /* SWITCH (sorted O(log n) binary search) */
        jint key = (jint)(uint32_t)w[WR(d)];
        uint32_t defPc = NVM_W(pc + 1u);
        uint32_t nCases = NVM_W(pc + 2u);
        uint32_t lo = 0u, hi = nCases;
        uint32_t target = defPc;
        while (lo < hi) {
            uint32_t mid = lo + ((hi - lo) >> 1);
            jint k = (jint)NVM_W(pc + 3u + mid * 2u);
            if (key == k) { target = NVM_W(pc + 3u + mid * 2u + 1u); break; }
            else if (key < k) hi = mid;
            else lo = mid + 1u;
        }
        pc = target; NVM_DISPATCH();
    }
    NVM_CASE(65) /* RET_VOID */
        if (needsJniFrame && env) fnj_aot_pop_frame(env, NULL);
        goto L_CLEAN_RET;

    NVM_CASE(66) { /* RET_W */
        uint64_t val = w[WR(d)];
        switch (p->retKind) {
        case 6: res.v.j = (jlong)val; break;
        case 7: res.v.f = fnj_bits_to_f32((uint32_t)val); break;
        case 8: res.v.d = fnj_bits_to_f64(val); break;
        default: res.v.i = (jint)(uint32_t)val; break;
        }
        if (needsJniFrame && env) fnj_aot_pop_frame(env, NULL);
        goto L_CLEAN_RET;
    }
    NVM_CASE(67) { /* RET_R */
        jobject rv = r[RR(d)];
        res.v.l = (needsJniFrame && env) ? fnj_aot_pop_frame(env, rv) : rv;
        goto L_CLEAN_RET;
    }
    NVM_CASE(68) { /* THROW */
        faultPc = pc;
        fnj_aot_throw_obj(env, r[RR(d)]);
        goto L_HANDLE_EXC;
    }

    /* Superinstructions (immediate folds, 3-op fused arithmetic, counted loop) */
    NVM_CASE(69) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] + imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(70) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] - imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(71) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] * imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(72) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] & imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(73) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] | imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(74) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] ^ imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(75) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] << (imm & 31u)); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(76) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)fnj_aot_ishr((jint)(uint32_t)w[a], (jint)imm); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(77) { uint32_t a = WR(NVM_W(pc + 1u)), imm = NVM_W(pc + 2u); w[WR(d)] = (uint64_t)(int64_t)(int32_t)((uint32_t)w[a] >> (imm & 31u)); pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(78) { uint32_t a = WR(NVM_W(pc + 1u)); int64_t imm = (int64_t)(int32_t)NVM_W(pc + 2u); w[WR(d)] = w[a] + (uint64_t)imm; pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(79) { uint32_t a = WR(NVM_W(pc + 1u)); int64_t imm = (int64_t)(int32_t)NVM_W(pc + 2u); w[WR(d)] = w[a] ^ (uint64_t)imm; pc += 3u; NVM_DISPATCH(); }
    NVM_CASE(80) { /* IADD_MUL: (a + b) * c */
        uint32_t p1 = NVM_W(pc + 1u), c = WR(NVM_W(pc + 2u));
        w[WR(d)] = (uint64_t)(int64_t)(int32_t)(((uint32_t)w[WR(p1 & 0xFFFFu)] + (uint32_t)w[WR(p1 >> 16)]) * (uint32_t)w[c]);
        pc += 3u; NVM_DISPATCH();
    }
    NVM_CASE(81) { /* IMUL_ADD: (a * b) + c */
        uint32_t p1 = NVM_W(pc + 1u), c = WR(NVM_W(pc + 2u));
        w[WR(d)] = (uint64_t)(int64_t)(int32_t)(((uint32_t)w[WR(p1 & 0xFFFFu)] * (uint32_t)w[WR(p1 >> 16)]) + (uint32_t)w[c]);
        pc += 3u; NVM_DISPATCH();
    }
    NVM_CASE(82) { /* IXOR_ADD: (a ^ b) + c */
        uint32_t p1 = NVM_W(pc + 1u), c = WR(NVM_W(pc + 2u));
        w[WR(d)] = (uint64_t)(int64_t)(int32_t)(((uint32_t)w[WR(p1 & 0xFFFFu)] ^ (uint32_t)w[WR(p1 >> 16)]) + (uint32_t)w[c]);
        pc += 3u; NVM_DISPATCH();
    }
    NVM_CASE(83) { /* IF_ICMP_IMM */
        jint imm = (jint)NVM_W(pc + 1u);
        uint32_t tgt = NVM_W(pc + 2u);
        pc = fnj_nvm_cond(sub, (jint)(uint32_t)w[WR(d)], imm) ? tgt : (pc + 3u);
        NVM_DISPATCH();
    }
    NVM_CASE(84) { /* IINC_IFLT */
        uint32_t p1 = NVM_W(pc + 1u);
        uint32_t imm = NVM_W(pc + 2u);
        uint32_t tgt = NVM_W(pc + 3u);
        jint next = (jint)((uint32_t)w[WR(p1 & 0xFFFFu)] + imm);
        w[WR(d)] = (uint64_t)(int64_t)next;
        pc = (next < (jint)(uint32_t)w[WR(p1 >> 16)]) ? tgt : (pc + 4u);
        NVM_DISPATCH();
    }
#if !defined(__GNUC__) && !defined(__clang__)
    default: goto L_POISON_RET;
    }
#endif

L_HANDLE_EXC:
    if (p->handlerCount > 0u) {
        int any = 0;
        for (uint32_t h = 0u; h < p->handlerCount; h++) {
            if (faultPc >= p->handlers[h].startPc && faultPc < p->handlers[h].endPc) { any = 1; break; }
        }
        if (any) {
            jobject ex = fnj_aot_exc_take(env);
            if (ex) {
                if (useSweep && fnj_trk_own_bank(env, &trk, ex, r, rCount) != 0) goto L_EXC_RET;
                for (uint32_t h = 0u; h < p->handlerCount; h++) {
                    const fnj_nvm_handler* he = &p->handlers[h];
                    if (faultPc < he->startPc || faultPc >= he->endPc) continue;
                    jint cm = fnj_aot_catch_match(env, ex, he->catchStrIdx, p->callerStrIdx);
                    if (cm < 0) goto L_EXC_RET;
                    if (cm > 0) {
                        r[RR(he->excReg)] = ex;
                        pc = he->handlerPc;
                        NVM_DISPATCH();
                    }
                }
                fnj_aot_rethrow(env, ex);
            }
        }
    }

L_EXC_RET:
    if (needsJniFrame && env) fnj_aot_pop_frame(env, NULL);
    res.threw = 1;
    goto L_CLEAN_RET;

L_POISON_RET:
    /* Silent key poisoning fallback: return corrupted deterministic bits without explicit tamper banner. */
    if (needsJniFrame && env) fnj_aot_pop_frame(env, NULL);
    if (p->retKind == 9u) res.v.l = NULL;
    else if (p->retKind != 0u) res.v.j = (jlong)(curTok ^ ((uint64_t)mkey << 17) ^ (uint64_t)pc);

L_CLEAN_RET:
    #undef NVM_W
    #undef WR
    #undef RR
    #undef NVM_OWN
    #undef NVM_EXC_CHECK
    #undef NVM_DISPATCH
    #undef NVM_CASE
    if (prev_ctx) fnj_ctx_restore(prev_ctx);
    fnj_trk_free(&trk);
    fnj_wipe(dec, codeLen * sizeof(uint32_t));
    if (p->const64Count > 0u) fnj_wipe(c64, p->const64Count * sizeof(uint64_t));
    if (dec != dec_stack) free(dec);
    if (c64 != c64_stack) free(c64);
    if (w != w_stack) free(w);
    if (r != r_stack) free(r);
    return res;
}
