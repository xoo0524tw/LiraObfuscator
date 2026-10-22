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
    g_code = code; g_inited = 1;
    uintptr_t tiny = activation_size(&env, 0), maximum = activation_size(&env, 1);
    printf("Native frame samples: tiny=%llu, maximum=%llu bytes\n", (unsigned long long)tiny, (unsigned long long)maximum);
    fflush(stdout);
    check(tiny < 11000, "tiny native entry stack budget");
    check(maximum > tiny + 3500 && maximum < 16000, "declared maximum frame retains full slot capacity");
    check(pushes == 2 && pops == 2 && !g_context, "native entry cleanup restores context");
    for (jint index = 2; index < 6; index++) {
        fnj_result rejected = fnj_exec(&env, index, NULL, NULL);
        check(rejected.threw && pushes == 2, "invalid shape rejected before variable allocation/JNI frame");
    }
    check(throws == 4, "all invalid stack/local shapes throw");
    printf("Native reference/frame checks passed: %d; max live=%d, threshold=%d, capacity=%d; tiny=%llu, maximum=%llu bytes\n",
           checks, live, FNJ_REF_LIMIT, FNJ_REF_LIMIT + 2, (unsigned long long)tiny, (unsigned long long)maximum);
    return 0;
}
