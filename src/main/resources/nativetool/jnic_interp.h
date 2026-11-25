/* Lira native runtime - shared declarations.
 * Generated jnic_data.c provides the extern data declared here.
 * Built with -fvisibility=hidden; only JNI exports are visible. */
#ifndef FNJ_INTERP_H
#define FNJ_INTERP_H

#include <jni.h>
#include <stdint.h>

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
extern const jint     fnj_clss[];        /* class-pool slots -> StrTab idx */
extern const fnj_exc  fnj_excs[];        extern const jint fnj_exc_count;
extern const fnj_mdef fnj_mdefs[];       extern const jint fnj_mdef_count;
extern const jint     fnj_remaps[];      /* concatenated per-class remap arrays */

extern const unsigned char fnj_blob[];   extern const jint fnj_blob_len;
extern const unsigned char fnj_key[32];  extern const uint32_t fnj_key_mask;
extern const unsigned char fnj_nonce[12];
extern const unsigned char fnj_blob_tag[16];

typedef union { jobject l; jint i; jfloat f; jlong j; jdouble d; } fnj_slot;
typedef struct { fnj_slot v; jint threw; } fnj_result;

jint fnj_init(JNIEnv* env);
void fnj_dispose(JNIEnv* env);
const char* fnj_str_at(jint idx);
fnj_result fnj_exec(JNIEnv* env, jint defIdx, jobject self, jvalue* argv);
jclass fnj_class(JNIEnv* env, jint strIdx);

#endif
