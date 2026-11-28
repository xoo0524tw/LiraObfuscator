/* Lira native runtime - shared declarations.
 * Generated jnic_data.c provides the extern data declared here.
 * Built with -fvisibility=hidden; only JNI exports are visible. */
#ifndef FNJ_INTERP_H
#define FNJ_INTERP_H

#include <jni.h>
#include <stdint.h>
#include <string.h>

typedef struct { jint clsStr, nameStr, descStr, kind, itf; } fnj_mref;
typedef struct { jint clsStr, nameStr, descStr, kind; } fnj_fref;
typedef struct { jint start, end, handler, catchStr; } fnj_exc;   /* catchStr = StrTab idx or -1 (any) */
/* retKind: 0=V 1=Z 2=B 3=C 4=S 5=I 6=J 7=F 8=D 9=L(obj) */
typedef struct { jint clsStr, nameStr, descStr, isStatic, retKind, codeOff, codeLen,
                 maxStack, maxLocals, excOff, excCount, remapBase; } fnj_mdef;

extern const jint          fnj_str_count;
extern const unsigned char fnj_str_blob[];  extern const jint fnj_str_blob_len;
extern const unsigned char fnj_str_key[32]; extern const uint32_t fnj_str_key_mask;
extern const unsigned char fnj_str_nonce[12];
extern const unsigned char fnj_str_tag[16];

extern const fnj_mref fnj_mrefs[];       extern const jint fnj_mref_count;
extern const fnj_fref fnj_frefs[];       extern const jint fnj_fref_count;
extern const jint     fnj_ints[];        extern const jint fnj_int_count;
extern const jlong    fnj_longs[];       extern const jint fnj_long_count;
extern const jfloat   fnj_floats[];      extern const jint fnj_float_count;
extern const jdouble  fnj_doubles[];     extern const jint fnj_double_count;
extern const jint     fnj_clss[];        extern const jint fnj_cls_count; /* class-pool slots -> StrTab idx */
extern const fnj_exc  fnj_excs[];        extern const jint fnj_exc_count;
extern const fnj_mdef fnj_mdefs[];       extern const jint fnj_mdef_count;
extern const jint     fnj_remaps[];      /* concatenated per-class remap arrays */

extern const unsigned char fnj_blob[];   extern const jint fnj_blob_len;
extern const unsigned char fnj_key[32];  extern const uint32_t fnj_key_mask;
extern const unsigned char fnj_nonce[12];
extern const unsigned char fnj_blob_tag[16];

/* Tier 2 Native Register VM (FNJV ABI v1) AEAD blob & expected clean integrity token */
extern const jint          fnj_nvm_count;
extern const unsigned char fnj_nvm_blob[];  extern const jint fnj_nvm_blob_len;
extern const unsigned char fnj_nvm_key[32]; extern const uint32_t fnj_nvm_key_mask;
extern const unsigned char fnj_nvm_nonce[12];
extern const unsigned char fnj_nvm_tag[16];
extern const uint64_t      fnj_expected_integrity_token;

typedef union { jobject l; jint i; jfloat f; jlong j; jdouble d; } fnj_slot;
typedef struct { fnj_slot v; jint threw; } fnj_result;

/* Core runtime lifecycle & resolution */
jint fnj_init(JNIEnv* env);
void fnj_dispose(JNIEnv* env);
const char* fnj_str_at(jint idx);
fnj_result fnj_exec(JNIEnv* env, jint defIdx, jobject self, jvalue* argv);
jclass fnj_class(JNIEnv* env, jint strIdx);
void fnj_bind_owner_class(JNIEnv* env, jclass cls);
jint fnj_register_natives(JNIEnv* env, jclass cls, const JNINativeMethod* methods, jint n);

typedef jint (*fnj_reg_fn)(JNIEnv*, jclass);
void fnj_register_target(JNIEnv* env, jclass target, const jint* nameIdxs, const fnj_reg_fn* regFns, jint count);

/* Native agent detection & capability integrity state (bitmask: 1=instrument, 2=jdwp, 4=attach, 8=transport, 16=debugger) */
uint32_t fnj_detect_agents(void);
uint64_t fnj_integrity_state(void);

/* Tier 1 Direct Native AOT & Tier 2 Native VM runtime helpers */
uint32_t fnj_aot_mba_zero(void);
jint fnj_aot_push_frame(JNIEnv* env, jint cap);
jobject fnj_aot_pop_frame(JNIEnv* env, jobject ret);
void* fnj_ctx_suspend(void);
void fnj_ctx_restore(void* prev);
void fnj_aot_sweep(JNIEnv* env, jobject* owned, jint* ownedCount, jobject** liveSlots, jint liveCount);

typedef struct {
    jobject* items;
    jint count;
    jint cap;
    jobject inlineBuf[64];
} fnj_ref_tracker;

void fnj_trk_init(fnj_ref_tracker* trk);
void fnj_trk_free(fnj_ref_tracker* trk);
jint fnj_trk_own_slots(JNIEnv* env, fnj_ref_tracker* trk, jobject ref, jobject** liveSlots, jint liveCount);
jint fnj_trk_own_bank(JNIEnv* env, fnj_ref_tracker* trk, jobject ref, jobject* rBank, uint32_t rCount);

jint fnj_aot_ishr(jint value, jint shift);
jlong fnj_aot_lshr(jlong value, jint shift);
jint fnj_aot_idiv(jint a, jint b);
jint fnj_aot_irem(jint a, jint b);
jlong fnj_aot_ldiv(jlong a, jlong b);
jlong fnj_aot_lrem(jlong a, jlong b);
jint fnj_aot_f2i(jfloat v);
jlong fnj_aot_f2l(jfloat v);
jint fnj_aot_d2i(jdouble v);
jlong fnj_aot_d2l(jdouble v);
jfloat fnj_aot_frem(jfloat a, jfloat b);
jdouble fnj_aot_drem(jdouble a, jdouble b);

static inline jfloat fnj_bits_to_f32(uint32_t bits) {
    jfloat f; memcpy(&f, &bits, sizeof(f)); return f;
}
static inline jdouble fnj_bits_to_f64(uint64_t bits) {
    jdouble d; memcpy(&d, &bits, sizeof(d)); return d;
}
static inline uint32_t fnj_f32_to_bits(jfloat f) {
    uint32_t bits; memcpy(&bits, &f, sizeof(bits)); return bits;
}
static inline uint64_t fnj_f64_to_bits(jdouble d) {
    uint64_t bits; memcpy(&bits, &d, sizeof(bits)); return bits;
}

/* Tier 2 Native Register VM runtime */
uint32_t fnj_nvm_ks(uint32_t methodKey, uint32_t pc);
jint fnj_nvm_load_buffer(const unsigned char* plain, jint plainLen, jint expectedCount);
void fnj_nvm_dispose(void);
fnj_result fnj_nvm_exec(JNIEnv* env, jint defIdx, jobject self, jvalue* argv);

jboolean fnj_aot_exc_check(JNIEnv* env);
jobject fnj_aot_exc_take(JNIEnv* env);
void fnj_aot_rethrow(JNIEnv* env, jobject ex);
void fnj_aot_throw_arith(JNIEnv* env);
void fnj_aot_throw_npe(JNIEnv* env);
void fnj_aot_throw_obj(JNIEnv* env, jobject ex);
jint fnj_aot_catch_match(JNIEnv* env, jobject ex, jint catchStrIdx, jint callerStrIdx);
jboolean fnj_aot_is_same_obj(JNIEnv* env, jobject a, jobject b);

jstring fnj_aot_str(JNIEnv* env, jint strIdx);
jobject fnj_aot_cls(JNIEnv* env, jint strIdx);
jobject fnj_aot_new_obj(JNIEnv* env, jint strIdx, jint callerStrIdx);
jobject fnj_aot_checkcast(JNIEnv* env, jobject obj, jint strIdx);
jint fnj_aot_instanceof(JNIEnv* env, jobject obj, jint strIdx);

jint fnj_aot_arrlen(JNIEnv* env, jobject arr);
jobject fnj_aot_new_prim_arr(JNIEnv* env, jint atype, jint len);
jobject fnj_aot_new_ref_arr(JNIEnv* env, jint strIdx, jint len);
jobject fnj_aot_multi_new_arr(JNIEnv* env, jint strIdx, jint ndims, const jint* dims);

jint fnj_aot_baload(JNIEnv* env, jobject arr, jint idx);
jint fnj_aot_caload(JNIEnv* env, jobject arr, jint idx);
jint fnj_aot_saload(JNIEnv* env, jobject arr, jint idx);
jint fnj_aot_iaload(JNIEnv* env, jobject arr, jint idx);
jlong fnj_aot_laload(JNIEnv* env, jobject arr, jint idx);
jfloat fnj_aot_faload(JNIEnv* env, jobject arr, jint idx);
jdouble fnj_aot_daload(JNIEnv* env, jobject arr, jint idx);
jobject fnj_aot_aaload(JNIEnv* env, jobject arr, jint idx);

void fnj_aot_bastore(JNIEnv* env, jobject arr, jint idx, jint v);
void fnj_aot_castore(JNIEnv* env, jobject arr, jint idx, jint v);
void fnj_aot_sastore(JNIEnv* env, jobject arr, jint idx, jint v);
void fnj_aot_iastore(JNIEnv* env, jobject arr, jint idx, jint v);
void fnj_aot_lastore(JNIEnv* env, jobject arr, jint idx, jlong v);
void fnj_aot_fastore(JNIEnv* env, jobject arr, jint idx, jfloat v);
void fnj_aot_dastore(JNIEnv* env, jobject arr, jint idx, jdouble v);
void fnj_aot_aastore(JNIEnv* env, jobject arr, jint idx, jobject v);

fnj_slot fnj_aot_getfield(JNIEnv* env, jint fslot, jobject obj, jint isStatic);
void fnj_aot_putfield(JNIEnv* env, jint fslot, jobject obj, fnj_slot v, jint isStatic);
fnj_slot fnj_aot_call(JNIEnv* env, jint mslot, jobject self, jint mode, jvalue* args);

#endif
