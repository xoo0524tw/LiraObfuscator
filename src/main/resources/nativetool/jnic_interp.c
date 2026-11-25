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

/* ---------------- caches ---------------- */

static unsigned char* g_code;
static _Atomic(jclass)* g_classes;      /* weak globals, per StrTab index */
static _Atomic(jmethodID)* g_mids;      /* per method-ref slot */
static _Atomic(jfieldID)* g_fids;       /* per field-ref slot */
static _Atomic(jstring)* g_strings;     /* per StrTab index */
static jclass g_boolArray;     /* [Z */
static jclass g_reflectArray;  /* java/lang/reflect/Array */
static jmethodID g_multiNew;
static jclass g_classClass;    /* java/lang/Class, for getComponentType */
static jmethodID g_getComponentType;
static _Atomic(jint) g_inited;
static atomic_flag g_init_lock = ATOMIC_FLAG_INIT;
typedef struct fnj_retired_weak { jclass weak; struct fnj_retired_weak* next; } fnj_retired_weak;
static fnj_retired_weak* g_retired_weaks;
static atomic_flag g_retired_lock = ATOMIC_FLAG_INIT;

/* Each native invocation owns strong local class roots until its local frame is popped.
   Stack-linked contexts preserve callback/reentrant roots and never retain Java loaders
   after return. Weak global cache entries cannot pin the DLL's initiating loader. */
typedef struct fnj_context { struct fnj_context* previous; jclass* classes; } fnj_context;
static _Thread_local fnj_context* g_context;

/* A Java method has at most 255 parameters and an array at most 255 dimensions, so these are
   provably sufficient rather than guessed headroom. The bounds are still checked at runtime:
   the descriptor and the dimension byte come from the constant pool, and JarRewriter.stripCode
   removes the Code attribute, so the JVM never verifies the original body. */
#define FNJ_MAX_ARGS 256
#define FNJ_MAX_DIMS 255

static void fnj_throw_by_name(JNIEnv* env, const char* cls, const char* msg);

/* ChaCha20 - MUST mirror Java ChaCha20.crypt bit-exactly (RFC 8439) */
static uint32_t fnj_rotl(uint32_t x, int n) {
    return (x << n) | (x >> (32 - n));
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

static void fnj_chacha20(uint8_t* data, size_t len, const uint8_t* key, const uint8_t* nonce) {
    uint32_t state[16], block[16];
    uint8_t keystream[64];
    size_t pos = 0, i;
    int j;

    state[0] = 0x61707865; state[1] = 0x3320646e; state[2] = 0x79622d32; state[3] = 0x6b206574;
    for (i = 0; i < 8; i++) {
        state[4 + i] = ((uint32_t)key[i * 4]) | ((uint32_t)key[i * 4 + 1] << 8) |
                       ((uint32_t)key[i * 4 + 2] << 16) | ((uint32_t)key[i * 4 + 3] << 24);
    }
    state[12] = 0;
    for (i = 0; i < 3; i++) {
        state[13 + i] = ((uint32_t)nonce[i * 4]) | ((uint32_t)nonce[i * 4 + 1] << 8) |
                        ((uint32_t)nonce[i * 4 + 2] << 16) | ((uint32_t)nonce[i * 4 + 3] << 24);
    }

    while (pos < len) {
        fnj_chacha20_block(block, state);
        for (j = 0; j < 16; j++) {
            keystream[j * 4] = (uint8_t)block[j];
            keystream[j * 4 + 1] = (uint8_t)(block[j] >> 8);
            keystream[j * 4 + 2] = (uint8_t)(block[j] >> 16);
            keystream[j * 4 + 3] = (uint8_t)(block[j] >> 24);
        }
        size_t take = (len - pos < 64) ? (len - pos) : 64;
        for (i = 0; i < take; i++) data[pos + i] ^= keystream[i];
        pos += 64;
        state[12]++;
    }
}

jint fnj_init(JNIEnv* env) {
    if (atomic_load_explicit(&g_inited, memory_order_acquire)) return 0;
    while (atomic_flag_test_and_set_explicit(&g_init_lock, memory_order_acquire)) { }
    if (atomic_load_explicit(&g_inited, memory_order_relaxed)) {
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return 0;
    }
    unsigned char* blob = (unsigned char*)malloc((size_t)fnj_blob_len);
    if (!blob) {
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return -1;
    }
    memcpy(blob, fnj_blob, (size_t)fnj_blob_len);
    fnj_chacha20(blob, (size_t)fnj_blob_len, fnj_key, fnj_nonce);
    if (fnj_blob_len < 4 || blob[0] != 'F' || blob[1] != 'N' || blob[2] != 'J' || blob[3] != 'C') {
        free(blob);
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return -2;
    }
    g_code = blob;
    g_classes = calloc((size_t)fnj_str_count, sizeof(*g_classes));
    g_mids = calloc((size_t)fnj_mref_count, sizeof(*g_mids));
    g_fids = calloc((size_t)fnj_fref_count, sizeof(*g_fids));
    g_strings = calloc((size_t)fnj_str_count, sizeof(*g_strings));
    if (!g_classes || !g_mids || !g_fids || !g_strings) {
        free(g_classes); free(g_mids); free(g_fids); free(g_strings); free(g_code);
        g_classes = NULL; g_mids = NULL; g_fids = NULL; g_strings = NULL; g_code = NULL;
        atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
        return -3;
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
          }
      } }
    atomic_store_explicit(&g_inited, 1, memory_order_release);
    atomic_flag_clear_explicit(&g_init_lock, memory_order_release);
    return 0;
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
    if (g_context && !g_context->classes) {
        g_context->classes = calloc((size_t)fnj_str_count, sizeof(jclass));
        if (!g_context->classes) { fnj_throw_by_name(env,"java/lang/OutOfMemoryError","fnj class roots"); return NULL; }
    }
    if (g_context && g_context->classes[strIdx]) return g_context->classes[strIdx];
    jclass oldWeak = atomic_load(&g_classes[strIdx]);
    if (oldWeak) {
        c = (*env)->NewLocalRef(env, oldWeak);
        if (c) { if (g_context) g_context->classes[strIdx]=c; return c; }
        if ((*env)->ExceptionCheck(env)) return NULL;
    }
    {
        static const char* prims[9] = {"int","void","long","double","float","boolean","byte","char","short"};
        static const char* boxes[9] = {"java/lang/Integer","java/lang/Void","java/lang/Long","java/lang/Double",
            "java/lang/Float","java/lang/Boolean","java/lang/Byte","java/lang/Character","java/lang/Short"};
        const char* n = fnj_strs[strIdx];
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
            c = (*env)->FindClass(env, n);
            if (!c) return NULL;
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
    if (g_context) g_context->classes[strIdx]=c;
    return c;
}

void fnj_dispose(JNIEnv* env) {
    jint i;
    if (g_classes) for (i=0;i<fnj_str_count;i++) {
        jclass c=atomic_load(&g_classes[i]); if(c)(*env)->DeleteWeakGlobalRef(env,c);
    }
    {
        fnj_retired_weak* node = g_retired_weaks;
        g_retired_weaks = NULL;
        while (node) {
            fnj_retired_weak* next = node->next;
            if (node->weak) (*env)->DeleteWeakGlobalRef(env, node->weak);
            free(node);
            node = next;
        }
    }
    if (g_strings) for (i=0;i<fnj_str_count;i++) {
        jstring s=atomic_load(&g_strings[i]); if(s)(*env)->DeleteGlobalRef(env,s);
    }
    if(g_boolArray)(*env)->DeleteGlobalRef(env,g_boolArray);
    if(g_reflectArray)(*env)->DeleteGlobalRef(env,g_reflectArray);
    if(g_classClass)(*env)->DeleteGlobalRef(env,g_classClass);
    free(g_classes); free(g_strings); free(g_mids); free(g_fids); free(g_code);
    g_classes=NULL; g_strings=NULL; g_mids=NULL; g_fids=NULL; g_code=NULL;
    g_boolArray=NULL; g_reflectArray=NULL; g_classClass=NULL; g_multiNew=NULL; g_getComponentType=NULL;
    atomic_store_explicit(&g_inited, 0, memory_order_release);
}

/* Catch type resolution is passive. FindClass would initialize a nonmatching catch
   class. Resolve using the declaring caller's loader without initializing the type. */
static jclass fnj_catch_class(JNIEnv* env, jint strIdx, jint callerIdx) {
    jclass owner=fnj_class(env,callerIdx), result=NULL;
    jobject loader=NULL; jstring name=NULL; char* dotted=NULL;
    jmethodID getLoader, forName;
    if(!owner)return NULL;
    getLoader=(*env)->GetMethodID(env,g_classClass,"getClassLoader","()Ljava/lang/ClassLoader;");
    if(!getLoader)return NULL;
    loader=(*env)->CallObjectMethod(env,owner,getLoader);
    if((*env)->ExceptionCheck(env))goto cleanup;
    dotted=malloc(strlen(fnj_strs[strIdx])+1);
    if(!dotted) { fnj_throw_by_name(env,"java/lang/OutOfMemoryError","fnj catch type"); goto cleanup; }
    strcpy(dotted,fnj_strs[strIdx]);
    for(char* p=dotted;*p;p++)if(*p=='/')*p='.';
    name=(*env)->NewStringUTF(env,dotted); if(!name)goto cleanup;
    forName=(*env)->GetStaticMethodID(env,g_classClass,"forName","(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;");
    if(!forName)goto cleanup;
    result=(jclass)(*env)->CallStaticObjectMethod(env,g_classClass,forName,name,JNI_FALSE,loader);
    if((*env)->ExceptionCheck(env))result=NULL;
cleanup:
    free(dotted); if(name)(*env)->DeleteLocalRef(env,name); if(loader)(*env)->DeleteLocalRef(env,loader);
    return result;
}

/* ---------------- helpers ---------------- */

static jmethodID fnj_mid(JNIEnv* env, jint slot, const fnj_mref* r, jclass owner, jint wantStatic) {
    jmethodID m = atomic_load(&g_mids[slot]);
    if (m) return m;
    m = wantStatic ? (*env)->GetStaticMethodID(env, owner, fnj_strs[r->nameStr], fnj_strs[r->descStr])
                   : (*env)->GetMethodID(env, owner, fnj_strs[r->nameStr], fnj_strs[r->descStr]);
    if (!m) return NULL;
    { jmethodID expected = NULL; if (!atomic_compare_exchange_strong(&g_mids[slot], &expected, m)) m = expected; }
    return m;
}

static jfieldID fnj_fid(JNIEnv* env, jint slot, const fnj_fref* r, jclass owner, jint wantStatic) {
    jfieldID f = atomic_load(&g_fids[slot]);
    if (f) return f;
    f = wantStatic ? (*env)->GetStaticFieldID(env, owner, fnj_strs[r->nameStr], fnj_strs[r->descStr])
                   : (*env)->GetFieldID(env, owner, fnj_strs[r->nameStr], fnj_strs[r->descStr]);
    if (!f) return NULL;
    { jfieldID expected = NULL; if (!atomic_compare_exchange_strong(&g_fids[slot], &expected, f)) f = expected; }
    return f;
}

static jstring fnj_str_obj(JNIEnv* env, jint slot) {
    jstring s = atomic_load(&g_strings[slot]);
    if (s) return s;
    jstring literal = (*env)->NewStringUTF(env, fnj_strs[slot]);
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
    const fnj_mref* mr = &fnj_mrefs[mslot];
    if (!owner) { owner = fnj_class(env, mr->clsStr); if (!owner) return r; }
    jmethodID mid = fnj_mid(env, mslot, mr, owner, mode == 2);
    if (!mid) return r;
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
    return r;
}

static fnj_slot fnj_get_field(JNIEnv* env, jint slot, jobject obj, jint isStatic) {
    fnj_slot r; r.j = 0;
    const fnj_fref* fr = &fnj_frefs[slot];
    jclass owner = fnj_class(env, fr->clsStr);
    jfieldID fid;
    if (!owner) return r;
    fid = fnj_fid(env, slot, fr, owner, isStatic);
    if (!fid) return r;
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
    return r;
}

static void fnj_put_field(JNIEnv* env, jint slot, jobject obj, jint isStatic, fnj_slot v) {
    const fnj_fref* fr = &fnj_frefs[slot];
    jclass owner = fnj_class(env, fr->clsStr);
    jfieldID fid;
    if (!owner) return;
    fid = fnj_fid(env, slot, fr, owner, isStatic);
    if (!fid) return;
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
    const fnj_mdef* md = &fnj_mdefs[defIdx];
    const unsigned char* code = g_code + md->codeOff;
    const jint* remap = fnj_remaps + md->remapBase;
    /* BytecodeGuard verifies these bounds again after NativeSemantics lowering.
       Validate before allocating, including for a damaged native metadata table.
       Tiny VM stubs/getters must not pay for 512 slots at every recursive entry. */
    if (md->maxStack < 0 || md->maxStack > FNJ_MAX_SLOTS ||
        md->maxLocals < 0 || md->maxLocals > FNJ_MAX_SLOTS) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: invalid frame limits");
        res.threw = 1; return res;
    }
    jint stackSlots = md->maxStack ? md->maxStack : 1;
    jint localSlots = md->maxLocals ? md->maxLocals : 1;
    fnj_slot st[stackSlots], va[localSlots];
    memset(st, 0, sizeof(st)); memset(va, 0, sizeof(va));
    jobject refs[FNJ_REF_LIMIT + 2];
    jint refCount = 0;
    jint sp = 0, pc = 0, pcOp = 0;
    jlong lw;

    if (!atomic_load_explicit(&g_inited, memory_order_acquire)) {
        fnj_throw_by_name(env, "java/lang/InternalError", "fnj: runtime not initialized");
        res.threw = 1; return res;
    }

    /* place arguments into locals */
    {
        jint vi = 0, ai = 0;
        const char* d = fnj_strs[md->descStr] + 1;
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
    fnj_context context = { g_context, NULL }; g_context = &context;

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
                jint np = g4s(code, p + 4), k;
                v = st[--sp].i;
                pc = pcOp + dflt;
                for (k = 0; k < np; k++) {
                    if (g4s(code, p + 8 + k * 8) == v) { pc = pcOp + g4s(code, p + 12 + k * 8); break; }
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
                  if (fnj_pop_args(env, fnj_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
                  selfv = st[--sp].l; FNJ_NULL_CHECK(selfv);
                  a = fnj_call(env, r & 0x0FFFFFFF, selfv, NULL, 0, args); FNJ_EXC_AT();
                  if (fnj_mrefs[r & 0x0FFFFFFF].kind != 0) FNJ_PUSH_BY_KIND(a, fnj_mrefs[r & 0x0FFFFFFF].kind); }
                break;
            }
            /* 0xB7 invokespecial */
            case 0xB7: {
                r = remap[(code[pc] << 8) | code[pc + 1]]; pc += 2;
                { jvalue args[FNJ_MAX_ARGS]; jobject selfv;
                  if (fnj_pop_args(env, fnj_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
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
                  if (fnj_pop_args(env, fnj_strs[fnj_mrefs[r & 0x0FFFFFFF].descStr], &sp, st, args, FNJ_MAX_ARGS) < 0) goto dispatch;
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
                           jmethodID modifiers=(*env)->GetMethodID(env,g_classClass,"getModifiers","()I");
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
        g_context=context.previous; free(context.classes);
        (*env)->PopLocalFrame(env, NULL);
        return res;

    done_obj:
        g_context=context.previous; free(context.classes);
        res.v.l = (*env)->PopLocalFrame(env, res.v.l);
        return res;

    uncaught:
        g_context=context.previous; free(context.classes);
        (*env)->PopLocalFrame(env, NULL);
        res.threw = 1;
        return res;
    }
}
