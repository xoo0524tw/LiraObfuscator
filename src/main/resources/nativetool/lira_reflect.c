/* Lira Windows x64 Reflective PE32+ In-Memory Loader (bootstrap stub).
 * Contains zero protected business logic or strings. Maps an AEAD-decrypted
 * core PE32+ DLL directly from a Java byte[] into memory with W^X section
 * protections, resolves imports/relocations, invokes DllMain & JNI_OnLoad,
 * and forwards registerNatives without writing the core DLL to disk or
 * registering it in the PEB module list. */
#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <stdatomic.h>

typedef jint (JNICALL *fnj_onload_t)(JavaVM*, void*);
typedef void (JNICALL *fnj_onunload_t)(JavaVM*, void*);
typedef void (JNICALL *fnj_reg1_t)(JNIEnv*, jclass, jobject);
typedef jlong (JNICALL *fnj_env0_t)(JNIEnv*, jclass);
typedef BOOL (WINAPI *fnj_dllmain_t)(HINSTANCE, DWORD, LPVOID);

static JavaVM* g_vm;
static unsigned char* g_image;
static SIZE_T g_image_size;
static fnj_dllmain_t g_core_dllmain;
static fnj_onunload_t g_core_onunload;
static _Atomic(uintptr_t) g_core_reg;
static _Atomic(uintptr_t) g_core_env;
static atomic_flag g_load_lock = ATOMIC_FLAG_INIT;

static DWORD section_protect(DWORD ch) {
    int r = (ch & IMAGE_SCN_MEM_READ) != 0;
    int w = (ch & IMAGE_SCN_MEM_WRITE) != 0;
    int x = (ch & IMAGE_SCN_MEM_EXECUTE) != 0;
    if (x) {
        if (w) return PAGE_EXECUTE_READWRITE;
        return r ? PAGE_EXECUTE_READ : PAGE_EXECUTE;
    }
    if (w) return PAGE_READWRITE;
    if (r) return PAGE_READONLY;
    return PAGE_NOACCESS;
}

static void* find_export(unsigned char* base, SIZE_T imageSize, const IMAGE_OPTIONAL_HEADER64* opt, const char* target) {
    const IMAGE_DATA_DIRECTORY* dir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    if (!dir->VirtualAddress || !dir->Size || dir->VirtualAddress >= imageSize) return NULL;
    const IMAGE_EXPORT_DIRECTORY* exp = (const IMAGE_EXPORT_DIRECTORY*)(base + dir->VirtualAddress);
    if (!exp->AddressOfNames || !exp->AddressOfFunctions || !exp->AddressOfNameOrdinals) return NULL;
    const uint32_t* names = (const uint32_t*)(base + exp->AddressOfNames);
    const uint32_t* funcs = (const uint32_t*)(base + exp->AddressOfFunctions);
    const uint16_t* ords  = (const uint16_t*)(base + exp->AddressOfNameOrdinals);
    for (uint32_t i = 0; i < exp->NumberOfNames; i++) {
        if (names[i] >= imageSize) continue;
        const char* name = (const char*)(base + names[i]);
        if (strcmp(name, target) == 0) {
            uint16_t ord = ords[i];
            if (ord < exp->NumberOfFunctions && funcs[ord] < imageSize) {
                return (void*)(base + funcs[ord]);
            }
        }
    }
    return NULL;
}

static void cleanup_image(unsigned char* base, fnj_dllmain_t dllmain, int attached) {
    if (!base) return;
    if (attached && dllmain) dllmain((HINSTANCE)base, DLL_PROCESS_DETACH, NULL);
    VirtualFree(base, 0, MEM_RELEASE);
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    (void)reserved;
    g_vm = vm;
    return JNI_VERSION_1_8;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void* reserved) {
    (void)reserved;
    if (g_core_onunload && vm) g_core_onunload(vm, NULL);
    atomic_store_explicit(&g_core_reg, 0u, memory_order_release);
    atomic_store_explicit(&g_core_env, 0u, memory_order_release);
    g_core_onunload = NULL;
    if (g_image) {
        cleanup_image(g_image, g_core_dllmain, 1);
        g_image = NULL;
        g_image_size = 0;
        g_core_dllmain = NULL;
    }
}

JNIEXPORT jboolean JNICALL Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_reflectLoad(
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
        HeapFree(GetProcessHeap(), 0, raw);
        atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
        return JNI_FALSE;
    }

    unsigned char* base = NULL;
    fnj_dllmain_t dllmain = NULL;
    int attached = 0;
    jboolean ok = JNI_FALSE;

    do {
        const IMAGE_DOS_HEADER* dos = (const IMAGE_DOS_HEADER*)raw;
        if (dos->e_magic != IMAGE_DOS_SIGNATURE || dos->e_lfanew < 0
                || (SIZE_T)dos->e_lfanew + sizeof(IMAGE_NT_HEADERS64) > (SIZE_T)peLen) break;
        const IMAGE_NT_HEADERS64* nt = (const IMAGE_NT_HEADERS64*)(raw + dos->e_lfanew);
        if (nt->Signature != IMAGE_NT_SIGNATURE
                || nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64
                || nt->OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR64_MAGIC) break;

        const IMAGE_OPTIONAL_HEADER64* opt = &nt->OptionalHeader;
        SIZE_T imageSize = opt->SizeOfImage;
        if (imageSize < opt->SizeOfHeaders || imageSize > (64u * 1024u * 1024u)
                || opt->SizeOfHeaders > (DWORD)peLen) break;

        base = (unsigned char*)VirtualAlloc(NULL, imageSize, MEM_RESERVE | MEM_COMMIT, PAGE_READWRITE);
        if (!base) break;
        memcpy(base, raw, opt->SizeOfHeaders);

        /* Copy PE sections */
        const IMAGE_SECTION_HEADER* sec = IMAGE_FIRST_SECTION(nt);
        int secOk = 1;
        for (WORD i = 0; i < nt->FileHeader.NumberOfSections; i++) {
            DWORD rawSize = sec[i].SizeOfRawData;
            DWORD rawPtr  = sec[i].PointerToRawData;
            DWORD va      = sec[i].VirtualAddress;
            if (rawSize == 0) continue;
            if ((SIZE_T)rawPtr + rawSize > (SIZE_T)peLen || (SIZE_T)va + rawSize > imageSize) {
                secOk = 0; break;
            }
            memcpy(base + va, raw + rawPtr, rawSize);
        }
        if (!secOk) break;

        /* Apply base relocations */
        intptr_t delta = (intptr_t)base - (intptr_t)opt->ImageBase;
        const IMAGE_DATA_DIRECTORY* relDir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
        if (delta != 0 && relDir->VirtualAddress && relDir->Size) {
            if ((SIZE_T)relDir->VirtualAddress + relDir->Size > imageSize) break;
            SIZE_T off = 0;
            int relOk = 1;
            while (off + sizeof(IMAGE_BASE_RELOCATION) <= relDir->Size) {
                const IMAGE_BASE_RELOCATION* blk = (const IMAGE_BASE_RELOCATION*)(base + relDir->VirtualAddress + off);
                if (blk->SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION) || off + blk->SizeOfBlock > relDir->Size) {
                    relOk = 0; break;
                }
                DWORD count = (blk->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(uint16_t);
                const uint16_t* entries = (const uint16_t*)(blk + 1);
                for (DWORD k = 0; k < count; k++) {
                    uint16_t type = entries[k] >> 12;
                    uint16_t rOff = entries[k] & 0x0FFFu;
                    SIZE_T patchVa = (SIZE_T)blk->VirtualAddress + rOff;
                    if (type == IMAGE_REL_BASED_DIR64) {
                        if (patchVa + 8 > imageSize) { relOk = 0; break; }
                        uint64_t* p = (uint64_t*)(base + patchVa);
                        *p = (uint64_t)((int64_t)*p + (int64_t)delta);
                    } else if (type == IMAGE_REL_BASED_HIGHLOW) {
                        if (patchVa + 4 > imageSize) { relOk = 0; break; }
                        uint32_t* p = (uint32_t*)(base + patchVa);
                        *p = (uint32_t)((int32_t)*p + (int32_t)delta);
                    } else if (type != IMAGE_REL_BASED_ABSOLUTE) {
                        relOk = 0; break;
                    }
                }
                if (!relOk) break;
                off += blk->SizeOfBlock;
            }
            if (!relOk) break;
        }

        /* Resolve Import Address Table */
        const IMAGE_DATA_DIRECTORY* impDir = &opt->DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
        if (impDir->VirtualAddress && impDir->Size) {
            if ((SIZE_T)impDir->VirtualAddress + impDir->Size > imageSize) break;
            const IMAGE_IMPORT_DESCRIPTOR* imp = (const IMAGE_IMPORT_DESCRIPTOR*)(base + impDir->VirtualAddress);
            int impOk = 1;
            for (; imp->Name != 0; imp++) {
                if (imp->Name >= imageSize) { impOk = 0; break; }
                HMODULE mod = LoadLibraryA((const char*)(base + imp->Name));
                if (!mod) { impOk = 0; break; }
                DWORD origRva = imp->OriginalFirstThunk ? imp->OriginalFirstThunk : imp->FirstThunk;
                DWORD iatRva  = imp->FirstThunk;
                if (origRva >= imageSize || iatRva >= imageSize) { impOk = 0; break; }
                const IMAGE_THUNK_DATA64* orig = (const IMAGE_THUNK_DATA64*)(base + origRva);
                IMAGE_THUNK_DATA64* iat        = (IMAGE_THUNK_DATA64*)(base + iatRva);
                for (; orig->u1.AddressOfData != 0; orig++, iat++) {
                    FARPROC proc = NULL;
                    if (IMAGE_SNAP_BY_ORDINAL64(orig->u1.Ordinal)) {
                        proc = GetProcAddress(mod, (LPCSTR)(uintptr_t)IMAGE_ORDINAL64(orig->u1.Ordinal));
                    } else {
                        if (orig->u1.AddressOfData + 2 >= imageSize) { impOk = 0; break; }
                        const IMAGE_IMPORT_BY_NAME* ibn = (const IMAGE_IMPORT_BY_NAME*)(base + orig->u1.AddressOfData);
                        proc = GetProcAddress(mod, (const char*)ibn->Name);
                    }
                    if (!proc) { impOk = 0; break; }
                    iat->u1.Function = (ULONGLONG)(uintptr_t)proc;
                }
                if (!impOk) break;
            }
            if (!impOk) break;
        }

        /* Locate core exports before protecting headers */
        fnj_onload_t coreOnLoad = (fnj_onload_t)find_export(base, imageSize, opt, "JNI_OnLoad");
        fnj_onunload_t coreOnUnload = (fnj_onunload_t)find_export(base, imageSize, opt, "JNI_OnUnload");
        fnj_reg1_t coreReg1 = (fnj_reg1_t)find_export(base, imageSize, opt,
                "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_registerNatives1");
        fnj_env0_t coreEnv0 = (fnj_env0_t)find_export(base, imageSize, opt,
                "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_envelope0");
        if (!coreOnLoad || !coreReg1) break;

        /* Apply W^X section protections */
        DWORD oldProt = 0;
        for (WORD i = 0; i < nt->FileHeader.NumberOfSections; i++) {
            SIZE_T sz = sec[i].Misc.VirtualSize ? sec[i].Misc.VirtualSize : sec[i].SizeOfRawData;
            if (sz == 0 || sec[i].VirtualAddress >= imageSize) continue;
            VirtualProtect(base + sec[i].VirtualAddress, sz, section_protect(sec[i].Characteristics), &oldProt);
        }
        /* Erase MZ magic signature from in-memory header and make headers read-only */
        base[0] = 0; base[1] = 0;
        VirtualProtect(base, opt->SizeOfHeaders, PAGE_READONLY, &oldProt);
        FlushInstructionCache(GetCurrentProcess(), base, imageSize);

        /* Execute DllMain(DLL_PROCESS_ATTACH) if present */
        if (opt->AddressOfEntryPoint != 0 && opt->AddressOfEntryPoint < imageSize) {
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
        atomic_store_explicit(&g_core_env, (uintptr_t)(const void*)coreEnv0, memory_order_release);
        atomic_store_explicit(&g_core_reg, (uintptr_t)(const void*)coreReg1, memory_order_release);
        ok = JNI_TRUE;
    } while (0);

    SecureZeroMemory(raw, (SIZE_T)peLen);
    HeapFree(GetProcessHeap(), 0, raw);
    if (!ok) cleanup_image(base, dllmain, attached);
    atomic_flag_clear_explicit(&g_load_lock, memory_order_release);
    return ok;
}

JNIEXPORT void JNICALL Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_reflectRegister(
        JNIEnv* env, jclass clazz, jobject target) {
    fnj_reg1_t fn = (fnj_reg1_t)(void*)atomic_load_explicit(&g_core_reg, memory_order_acquire);
    if (fn) {
        fn(env, clazz, target);
    } else {
        jclass err = (*env)->FindClass(env, "java/lang/UnsatisfiedLinkError");
        if (err) (*env)->ThrowNew(env, err, "reflective core not loaded");
    }
}

JNIEXPORT jlong JNICALL Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_reflectEnvelope(
        JNIEnv* env, jclass clazz) {
    fnj_env0_t fn = (fnj_env0_t)(void*)atomic_load_explicit(&g_core_env, memory_order_acquire);
    return fn ? fn(env, clazz) : 0LL;
}
#endif
