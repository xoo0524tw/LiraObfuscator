/* Separate translation unit: fnj_exec must not specialize away its frame storage. */
#include "jnic_interp.h"
const jint fnj_str_count = 1;
const unsigned char fnj_str_blob[] = {0}; const jint fnj_str_blob_len = 0;
const unsigned char fnj_str_key[32] = {0}; const uint32_t fnj_str_key_mask = 0;
const unsigned char fnj_str_nonce[12] = {0};
const unsigned char fnj_str_tag[16] = {0};
const fnj_mref fnj_mrefs[] = {{0}}; const jint fnj_mref_count = 0;
const fnj_fref fnj_frefs[] = {{0}}; const jint fnj_fref_count = 0;
const jint fnj_ints[] = {0}; const jint fnj_int_count = 0;
const jlong fnj_longs[] = {0}; const jint fnj_long_count = 0;
const jfloat fnj_floats[] = {0}; const jint fnj_float_count = 0;
const jdouble fnj_doubles[] = {0}; const jint fnj_double_count = 0;
const jint fnj_clss[] = {0}; const jint fnj_cls_count = 0;
const fnj_exc fnj_excs[] = {{0}}; const jint fnj_exc_count = 0;
const fnj_mdef fnj_mdefs[] = {
    {.isStatic=1, .codeLen=1, .maxStack=0, .maxLocals=0},
    {.isStatic=1, .codeLen=1, .maxStack=256, .maxLocals=256},
    {.isStatic=1, .codeLen=1, .maxStack=-1, .maxLocals=0},
    {.isStatic=1, .codeLen=1, .maxStack=257, .maxLocals=256},
    {.isStatic=1, .codeLen=1, .maxStack=0, .maxLocals=-1},
    {.isStatic=1, .codeLen=1, .maxStack=256, .maxLocals=257}
};
const jint fnj_mdef_count = 6;
const jint fnj_remaps[] = {0};
const unsigned char fnj_blob[] = {0}; const jint fnj_blob_len = 0;
const unsigned char fnj_key[32] = {0}; const uint32_t fnj_key_mask = 0;
const unsigned char fnj_nonce[12] = {0};
const unsigned char fnj_blob_tag[16] = {0};
const jint fnj_nvm_count = 0;
const unsigned char fnj_nvm_blob[] = {0}; const jint fnj_nvm_blob_len = 0;
const unsigned char fnj_nvm_key[32] = {0}; const uint32_t fnj_nvm_key_mask = 0;
const unsigned char fnj_nvm_nonce[12] = {0};
const unsigned char fnj_nvm_tag[16] = {0};
const uint64_t fnj_expected_integrity_token = 0x4C49524153344F4BULL;
