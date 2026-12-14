/* Lira Windows x64 Reflective PE32+ In-Memory Loader (bootstrap stub).
 * Contains zero protected business logic or strings. Maps an AEAD-decrypted
 * core PE32+ DLL directly from a Java byte[] into memory with W^X section
 * protections, resolves imports/relocations, invokes DllMain & JNI_OnLoad,
 * and forwards registerNatives without writing the core DLL to disk or
 * registering it in the PEB module list. */
#if defined(_WIN32) && (defined(_M_X64) || defined(__x86_64__))
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <jni.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <stdatomic.h>

typedef jint (JNICALL *fnj_onload_t)(JavaVM*, void*);
typedef void (JNICALL *fnj_onunload_t)(JavaVM*, void*);
typedef void (JNICALL *fnj_reg1_t)(JNIEnv*, jclass, jclass);
typedef jlong (JNICALL *fnj_env0_t)(JNIEnv*, jclass);
typedef BOOL (WINAPI *fnj_dllmain_t)(HINSTANCE, DWORD, LPVOID);

static JavaVM* g_vm;
static unsigned char* g_image;
static SIZE_T g_image_size;
static fnj_dllmain_t g_core_dllmain;
static fnj_onunload_t g_core_onunload;
static PRUNTIME_FUNCTION g_pdata;
static _Atomic(uintptr_t) g_core_reg;
static _Atomic(uintptr_t) g_core_env;
static atomic_flag g_load_lock = ATOMIC_FLAG_INIT;

static inline int in_bounds(SIZE_T off, SIZE_T sz, SIZE_T limit) {
    return off <= limit && sz <= limit - off;
}

static inline int safe_cstr_ok(const unsigned char* base, SIZE_T off, SIZE_T limit) {
    if (off >= limit) return 0;
    return memchr(base + off, 0, limit - off) != NULL;
}

static DWORD section_protect(DWORD ch) {
    int r = (ch & IMAGE_SCN_MEM_READ) != 0;
    int w = (ch & IMAGE_SCN_MEM_WRITE) != 0;
    int x = (ch & IMAGE_SCN_MEM_EXECUTE) != 0;
    if (x && w) return 0; /* Strict W^X: reject writable+executable sections */
    if (x) return r ? PAGE_EXECUTE_READ : PAGE_EXECUTE;
    if (w) return PAGE_READWRITE;
    if (r) return PAGE_READONLY;
    return PAGE_NOACCESS;
}

static void* find_export(unsigned char* base, SIZE_T imageSize, const IMAGE_OPTIONAL_HEADER64* opt, const char* target) {
    if (opt->NumberOfRvaAndSizes <= IMAGE_DIRECTORY_ENTRY_EXPORT) return NULL;
    const IMAGE_DATA_DIRECTORY* dir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    if (!dir->VirtualAddress || dir->Size < sizeof(IMAGE_EXPORT_DIRECTORY)
            || !in_bounds(dir->VirtualAddress, dir->Size, imageSize)) return NULL;
    const IMAGE_EXPORT_DIRECTORY* exp = (const IMAGE_EXPORT_DIRECTORY*)(base + dir->VirtualAddress);
    if (!exp->AddressOfNames || !exp->AddressOfFunctions || !exp->AddressOfNameOrdinals) return NULL;
    if (exp->NumberOfNames > imageSize / sizeof(uint32_t)
            || exp->NumberOfFunctions > imageSize / sizeof(uint32_t)) return NULL;
    if (!in_bounds(exp->AddressOfNames, (SIZE_T)exp->NumberOfNames * sizeof(uint32_t), imageSize)
            || !in_bounds(exp->AddressOfNameOrdinals, (SIZE_T)exp->NumberOfNames * sizeof(uint16_t), imageSize)
            || !in_bounds(exp->AddressOfFunctions, (SIZE_T)exp->NumberOfFunctions * sizeof(uint32_t), imageSize)) {
        return NULL;
    }
    const uint32_t* names = (const uint32_t*)(base + exp->AddressOfNames);
    const uint32_t* funcs = (const uint32_t*)(base + exp->AddressOfFunctions);
    const uint16_t* ords  = (const uint16_t*)(base + exp->AddressOfNameOrdinals);
    for (uint32_t i = 0; i < exp->NumberOfNames; i++) {
        if (!safe_cstr_ok(base, names[i], imageSize)) continue;
        const char* name = (const char*)(base + names[i]);
        if (strcmp(name, target) == 0) {
            uint16_t ord = ords[i];
            if (ord < exp->NumberOfFunctions) {
                uint32_t fnRva = funcs[ord];
                /* Reject null RVAs, out-of-image RVAs, and forwarded exports inside export directory */
                if (fnRva == 0 || fnRva >= imageSize) return NULL;
                if (fnRva >= dir->VirtualAddress && fnRva < dir->VirtualAddress + dir->Size) return NULL;
                return (void*)(base + fnRva);
            }
        }
    }
    return NULL;
}

static void cleanup_image(unsigned char* base, fnj_dllmain_t dllmain, int attached, PRUNTIME_FUNCTION pdata) {
    if (!base) return;
    if (attached && dllmain) dllmain((HINSTANCE)base, DLL_PROCESS_DETACH, NULL);
    if (pdata) RtlDeleteFunctionTable(pdata);
    VirtualFree(base, 0, MEM_RELEASE);
}

#ifndef LIRA_LOADER_CLASS
#define LIRA_LOADER_CLASS "net/allenpixel/obfuscator/nativeloader/NativeLoader"
#endif
#ifndef LIRA_M_RLOAD
#define LIRA_M_RLOAD "reflectLoad"
#endif
#ifndef LIRA_M_RREG
#define LIRA_M_RREG "reflectRegister"
#endif
#ifndef LIRA_M_RENV
#define LIRA_M_RENV "reflectEnvelope"
#endif
#ifndef LIRA_CORE_REG
#define LIRA_CORE_REG "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_registerNatives1"
#endif
#ifndef LIRA_CORE_ENV
#define LIRA_CORE_ENV "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_envelope0"
#endif

static jboolean JNICALL lira_reflect_load(JNIEnv* env, jclass clazz, jbyteArray peBytes);
static void JNICALL lira_reflect_register(JNIEnv* env, jclass clazz, jclass target);
static jlong JNICALL lira_reflect_envelope(JNIEnv* env, jclass clazz);

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    (void)reserved;
    g_vm = vm;
    JNIEnv* env = NULL;
    if ((*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_8) != JNI_OK || !env) return JNI_ERR;
    jclass cls = (*env)->FindClass(env, LIRA_LOADER_CLASS);
    if (!cls) return JNI_ERR;
    static const JNINativeMethod methods[] = {
        { (char*)LIRA_M_RLOAD, (char*)"([B)Z", (void*)&lira_reflect_load },
        { (char*)LIRA_M_RREG,  (char*)"(Ljava/lang/Class;)V", (void*)&lira_reflect_register },
        { (char*)LIRA_M_RENV,  (char*)"()J", (void*)&lira_reflect_envelope },
    };
    if ((*env)->RegisterNatives(env, cls, methods, 3) != 0) return JNI_ERR;
    return JNI_VERSION_1_8;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void* reserved) {
    (void)reserved;
    while (atomic_flag_test_and_set_explicit(&g_load_lock, memory_order_acquire)) {}
    fnj_onunload_t coreOnUnload = g_core_onunload;
    unsigned char* img = g_image;
    fnj_dllmain_t dllmain = g_core_dllmain;
    PRUNTIME_FUNCTION pdata = g_pdata;
    atomic_store_explicit(&g_core_reg, 0u, memory_order_release);
    atomic_store_explicit(&g_core_env, 0u, memory_order_release);
    g_core_onunload = NULL;
    g_image = NULL;
    g_image_size = 0;
    g_core_dllmain = NULL;
    g_pdata = NULL;
    if (coreOnUnload && vm) coreOnUnload(vm, NULL);
    if (img) cleanup_image(img, dllmain, 1, pdata);
    atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
}

static jboolean JNICALL lira_reflect_load(
        JNIEnv* env, jclass clazz, jbyteArray peBytes) {
    (void)clazz;
    if (!peBytes || !g_vm) return JNI_FALSE;
    while (atomic_flag_test_and_set_explicit(&g_load_lock, memory_order_acquire)) {}
    if (atomic_load_explicit(&g_core_reg, memory_order_acquire) != 0u) {
        atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
        return JNI_TRUE;
    }

    jsize peLen = (*env)->GetArrayLength(env, peBytes);
    if (peLen < (jsize)sizeof(IMAGE_DOS_HEADER) || peLen > (64 * 1024 * 1024)) {
        atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
        return JNI_FALSE;
    }
    unsigned char* raw = (unsigned char*)HeapAlloc(GetProcessHeap(), 0, (SIZE_T)peLen);
    if (!raw) {
        atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
        return JNI_FALSE;
    }
    (*env)->GetByteArrayRegion(env, peBytes, 0, peLen, (jbyte*)raw);
    if ((*env)->ExceptionCheck(env)) {
        SecureZeroMemory(raw, (SIZE_T)peLen);
        HeapFree(GetProcessHeap(), 0, raw);
        atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
        return JNI_FALSE;
    }

    unsigned char* base = NULL;
    fnj_dllmain_t dllmain = NULL;
    PRUNTIME_FUNCTION pdata = NULL;
    int attached = 0;
    jboolean ok = JNI_FALSE;

    do {
        const IMAGE_DOS_HEADER* dos = (const IMAGE_DOS_HEADER*)raw;
        if (dos->e_magic != IMAGE_DOS_SIGNATURE
                || dos->e_lfanew < (LONG)sizeof(IMAGE_DOS_HEADER)
                || (dos->e_lfanew & 3) != 0
                || !in_bounds((SIZE_T)dos->e_lfanew, sizeof(IMAGE_NT_HEADERS64), (SIZE_T)peLen)) break;
        const IMAGE_NT_HEADERS64* nt = (const IMAGE_NT_HEADERS64*)(raw + dos->e_lfanew);
        if (nt->Signature != IMAGE_NT_SIGNATURE
                || nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64
                || nt->FileHeader.SizeOfOptionalHeader < sizeof(IMAGE_OPTIONAL_HEADER64)
                || nt->OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR64_MAGIC) break;

        SIZE_T optOff = (SIZE_T)dos->e_lfanew + offsetof(IMAGE_NT_HEADERS64, OptionalHeader);
        if (!in_bounds(optOff, nt->FileHeader.SizeOfOptionalHeader, (SIZE_T)peLen)) break;
        SIZE_T secOff = optOff + nt->FileHeader.SizeOfOptionalHeader;
        SIZE_T secBytes = (SIZE_T)nt->FileHeader.NumberOfSections * sizeof(IMAGE_SECTION_HEADER);
        if (!in_bounds(secOff, secBytes, (SIZE_T)peLen)) break;

        const IMAGE_OPTIONAL_HEADER64* opt = &nt->OptionalHeader;
        SIZE_T imageSize = opt->SizeOfImage;
        if (opt->SizeOfHeaders < sizeof(IMAGE_DOS_HEADER)
                || imageSize < opt->SizeOfHeaders
                || imageSize > (64u * 1024u * 1024u)
                || opt->SizeOfHeaders > (DWORD)peLen) break;

        base = (unsigned char*)VirtualAlloc(NULL, imageSize, MEM_RESERVE | MEM_COMMIT, PAGE_READWRITE);
        if (!base) break;
        memcpy(base, raw, opt->SizeOfHeaders);

        /* Copy PE sections */
        const IMAGE_SECTION_HEADER* sec = (const IMAGE_SECTION_HEADER*)(raw + secOff);
        int secOk = 1;
        for (WORD i = 0; i < nt->FileHeader.NumberOfSections; i++) {
            DWORD rawSize = sec[i].SizeOfRawData;
            DWORD rawPtr  = sec[i].PointerToRawData;
            DWORD va      = sec[i].VirtualAddress;
            if (rawSize == 0) continue;
            SIZE_T copySize = rawSize;
            if (sec[i].Misc.VirtualSize > 0 && sec[i].Misc.VirtualSize < copySize) {
                copySize = sec[i].Misc.VirtualSize;
            }
            if (!in_bounds(rawPtr, copySize, (SIZE_T)peLen) || !in_bounds(va, copySize, imageSize)) {
                secOk = 0; break;
            }
            memcpy(base + va, raw + rawPtr, copySize);
        }
        if (!secOk) break;

        /* Apply base relocations (fail closed if rebased without a valid relocation directory) */
        uint64_t delta = (uint64_t)(uintptr_t)base - (uint64_t)opt->ImageBase;
        if (delta != 0u) {
            if (opt->NumberOfRvaAndSizes <= IMAGE_DIRECTORY_ENTRY_BASERELOC) break;
            const IMAGE_DATA_DIRECTORY* relDir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
            if (!relDir->VirtualAddress || relDir->Size < sizeof(IMAGE_BASE_RELOCATION)
                    || !in_bounds(relDir->VirtualAddress, relDir->Size, imageSize)) break;
            SIZE_T off = 0;
            int relOk = 1;
            while (off + sizeof(IMAGE_BASE_RELOCATION) <= relDir->Size) {
                IMAGE_BASE_RELOCATION blk;
                memcpy(&blk, base + relDir->VirtualAddress + off, sizeof(blk));
                if (blk.SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION)
                        || (blk.SizeOfBlock & 1u) != 0u
                        || !in_bounds(off, blk.SizeOfBlock, relDir->Size)) {
                    relOk = 0; break;
                }
                DWORD count = (blk.SizeOfBlock - (DWORD)sizeof(IMAGE_BASE_RELOCATION)) / (DWORD)sizeof(uint16_t);
                const unsigned char* entryPtr = base + relDir->VirtualAddress + off + sizeof(IMAGE_BASE_RELOCATION);
                for (DWORD k = 0; k < count; k++) {
                    uint16_t entry = 0;
                    memcpy(&entry, entryPtr + (SIZE_T)k * sizeof(uint16_t), sizeof(entry));
                    uint16_t type = entry >> 12;
                    uint16_t rOff = entry & 0x0FFFu;
                    if (!in_bounds(blk.VirtualAddress, rOff, imageSize)) { relOk = 0; break; }
                    SIZE_T patchVa = (SIZE_T)blk.VirtualAddress + rOff;
                    if (type == IMAGE_REL_BASED_DIR64) {
                        if (!in_bounds(patchVa, sizeof(uint64_t), imageSize)) { relOk = 0; break; }
                        uint64_t v = 0;
                        memcpy(&v, base + patchVa, sizeof(v));
                        v += delta;
                        memcpy(base + patchVa, &v, sizeof(v));
                    } else if (type == IMAGE_REL_BASED_HIGHLOW) {
                        if (!in_bounds(patchVa, sizeof(uint32_t), imageSize)) { relOk = 0; break; }
                        uint32_t v = 0;
                        memcpy(&v, base + patchVa, sizeof(v));
                        v += (uint32_t)delta;
                        memcpy(base + patchVa, &v, sizeof(v));
                    } else if (type != IMAGE_REL_BASED_ABSOLUTE) {
                        relOk = 0; break;
                    }
                }
                if (!relOk) break;
                off += blk.SizeOfBlock;
            }
            if (!relOk) break;
        }

        /* Resolve Import Address Table with strict directory/thunk/string bounds */
        if (opt->NumberOfRvaAndSizes > IMAGE_DIRECTORY_ENTRY_IMPORT) {
            const IMAGE_DATA_DIRECTORY* impDir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
            if (impDir->VirtualAddress && impDir->Size) {
                if (!in_bounds(impDir->VirtualAddress, impDir->Size, imageSize)) break;
                int impOk = 1;
                SIZE_T impOff = 0;
                for (; impOff + sizeof(IMAGE_IMPORT_DESCRIPTOR) <= impDir->Size; impOff += sizeof(IMAGE_IMPORT_DESCRIPTOR)) {
                    IMAGE_IMPORT_DESCRIPTOR imp;
                    memcpy(&imp, base + impDir->VirtualAddress + impOff, sizeof(imp));
                    if (imp.Name == 0 && imp.FirstThunk == 0 && imp.OriginalFirstThunk == 0) break;
                    if (!safe_cstr_ok(base, imp.Name, imageSize)) { impOk = 0; break; }
                    HMODULE mod = LoadLibraryA((const char*)(base + imp.Name));
                    if (!mod) { impOk = 0; break; }
                    DWORD origRva = imp.OriginalFirstThunk ? imp.OriginalFirstThunk : imp.FirstThunk;
                    DWORD iatRva  = imp.FirstThunk;
                    if (origRva == 0 || iatRva == 0) { impOk = 0; break; }
                    SIZE_T origOff = origRva;
                    SIZE_T iatOff  = iatRva;
                    int termFound = 0;
                    while (in_bounds(origOff, sizeof(IMAGE_THUNK_DATA64), imageSize)
                            && in_bounds(iatOff, sizeof(IMAGE_THUNK_DATA64), imageSize)) {
                        IMAGE_THUNK_DATA64 origThunk;
                        memcpy(&origThunk, base + origOff, sizeof(origThunk));
                        if (origThunk.u1.AddressOfData == 0) { termFound = 1; break; }
                        FARPROC proc = NULL;
                        if (IMAGE_SNAP_BY_ORDINAL64(origThunk.u1.Ordinal)) {
                            proc = GetProcAddress(mod, (LPCSTR)(uintptr_t)IMAGE_ORDINAL64(origThunk.u1.Ordinal));
                        } else {
                            ULONGLONG ibnRva = origThunk.u1.AddressOfData;
                            if (ibnRva > (ULONGLONG)imageSize
                                    || !in_bounds((SIZE_T)ibnRva, 3u, imageSize)
                                    || !safe_cstr_ok(base, (SIZE_T)ibnRva + 2u, imageSize)) {
                                impOk = 0; break;
                            }
                            proc = GetProcAddress(mod, (const char*)(base + (SIZE_T)ibnRva + 2u));
                        }
                        if (!proc) { impOk = 0; break; }
                        IMAGE_THUNK_DATA64 iatThunk;
                        iatThunk.u1.Function = (ULONGLONG)(uintptr_t)proc;
                        memcpy(base + iatOff, &iatThunk, sizeof(iatThunk));
                        origOff += sizeof(IMAGE_THUNK_DATA64);
                        iatOff  += sizeof(IMAGE_THUNK_DATA64);
                    }
                    if (!impOk || !termFound) { impOk = 0; break; }
                }
                if (!impOk) break;
            }
        }

        /* Locate required core exports before protecting headers */
        fnj_onload_t coreOnLoad = (fnj_onload_t)find_export(base, imageSize, opt, "JNI_OnLoad");
        fnj_onunload_t coreOnUnload = (fnj_onunload_t)find_export(base, imageSize, opt, "JNI_OnUnload");
        fnj_reg1_t coreReg1 = (fnj_reg1_t)find_export(base, imageSize, opt, LIRA_CORE_REG);
        fnj_env0_t coreEnv0 = (fnj_env0_t)find_export(base, imageSize, opt, LIRA_CORE_ENV);
        if (!coreOnLoad || !coreReg1 || !coreEnv0) break;

        /* Erase MZ magic signature, protect headers first, then apply strict W^X section protections */
        DWORD oldProt = 0;
        base[0] = 0; base[1] = 0;
        if (!VirtualProtect(base, opt->SizeOfHeaders, PAGE_READONLY, &oldProt)) break;
        int protOk = 1;
        for (WORD i = 0; i < nt->FileHeader.NumberOfSections; i++) {
            SIZE_T sz = sec[i].Misc.VirtualSize ? sec[i].Misc.VirtualSize : sec[i].SizeOfRawData;
            if (sz == 0) continue;
            if (!in_bounds(sec[i].VirtualAddress, sz, imageSize)) { protOk = 0; break; }
            DWORD prot = section_protect(sec[i].Characteristics);
            if (prot == 0 || !VirtualProtect(base + sec[i].VirtualAddress, sz, prot, &oldProt)) {
                protOk = 0; break;
            }
        }
        if (!protOk) break;
        FlushInstructionCache(GetCurrentProcess(), base, imageSize);

        /* Register x64 .pdata unwind table if declared; reject malformed directory fail-closed */
        if (opt->NumberOfRvaAndSizes > IMAGE_DIRECTORY_ENTRY_EXCEPTION) {
            const IMAGE_DATA_DIRECTORY* excDir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_EXCEPTION];
            if (excDir->VirtualAddress != 0 || excDir->Size != 0) {
                if (excDir->VirtualAddress == 0 || (excDir->VirtualAddress & 3u) != 0
                        || excDir->Size < sizeof(RUNTIME_FUNCTION)
                        || (excDir->Size % sizeof(RUNTIME_FUNCTION)) != 0
                        || !in_bounds(excDir->VirtualAddress, excDir->Size, imageSize)) break;
                PRUNTIME_FUNCTION rf = (PRUNTIME_FUNCTION)(base + excDir->VirtualAddress);
                DWORD rfCount = excDir->Size / (DWORD)sizeof(RUNTIME_FUNCTION);
                if (!RtlAddFunctionTable(rf, rfCount, (DWORD64)(uintptr_t)base)) break;
                pdata = rf;
            }
        }

        /* Execute DllMain(DLL_PROCESS_ATTACH) if present */
        if (opt->AddressOfEntryPoint != 0) {
            if (opt->AddressOfEntryPoint >= imageSize) break;
            dllmain = (fnj_dllmain_t)(base + opt->AddressOfEntryPoint);
            if (!dllmain((HINSTANCE)base, DLL_PROCESS_ATTACH, NULL)) break;
            attached = 1;
        }

        /* Execute core JNI_OnLoad (AEAD verification + runtime init) */
        if (coreOnLoad(g_vm, NULL) != JNI_VERSION_1_8) break;

        g_image = base;
        g_image_size = imageSize;
        g_core_dllmain = dllmain;
        g_core_onunload = coreOnUnload;
        g_pdata = pdata;
        atomic_store_explicit(&g_core_env, (uintptr_t)(const void*)coreEnv0, memory_order_release);
        atomic_store_explicit(&g_core_reg, (uintptr_t)(const void*)coreReg1, memory_order_release);
        ok = JNI_TRUE;
    } while (0);

    SecureZeroMemory(raw, (SIZE_T)peLen);
    HeapFree(GetProcessHeap(), 0, raw);
    if (!ok) cleanup_image(base, dllmain, attached, pdata);
    atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
    return ok;
}

static void JNICALL lira_reflect_register(
        JNIEnv* env, jclass clazz, jclass target) {
    fnj_reg1_t fn = (fnj_reg1_t)(void*)atomic_load_explicit(&g_core_reg, memory_order_acquire);
    if (fn) {
        fn(env, clazz, target);
    } else {
        jclass err = (*env)->FindClass(env, "java/lang/UnsatisfiedLinkError");
        if (err) (*env)->ThrowNew(env, err, "reflective core not loaded");
    }
}

static jlong JNICALL lira_reflect_envelope(
        JNIEnv* env, jclass clazz) {
    fnj_env0_t fn = (fnj_env0_t)(void*)atomic_load_explicit(&g_core_env, memory_order_acquire);
    return fn ? fn(env, clazz) : 0LL;
}
#endif
