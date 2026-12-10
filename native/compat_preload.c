// LD_PRELOAD bridge loaded into the guest's zygote and SurfaceFlinger.
//
// 1. Parcel::compareData(const Parcel&) became a const member function in Android 17
//    (_ZNK...) while Android 15 callers import the non-const name (_ZN...). Same calling
//    convention (this pointer + one reference), so forward the call.
//
// 2. AServiceManager_addService: a GSI built for other hardware registers services the
//    host does not declare (the MediaTek SurfaceFlinger adds
//    aidl.vendor.mediatek.framework.mtksf_ext.IMtkSF_ext/default). The host's
//    servicemanager refuses those, and SurfaceFlinger CHECK-fails on any non-OK status.
//    Let the real call run; if it fails, log it and report success so the process
//    carries on without that optional service.
#include <android/log.h>
#include <ctype.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stddef.h>

// Overlay library switches. Everything below that is not needed just to start the guest at
// all (the numbered sections 1-5: the binder spelling bridge, the process group and
// service registration tolerance, the IServiceManager renumbering, uname, and the
// shutdown guard) is a separate fix the user can turn on or off in the app. The app writes
// the selected overlay ids to GSIBOOT_FIXES as a comma-separated list; the ids below are the
// same ones assets/overlay_library.txt uses. GSIBOOT_FIXES unset means every fix is on.
enum {
    FIX_KEYSTORE,     // keystore_guard: IKeystoreMaintenance / IKeystoreAuthorization stay local
    FIX_OEMNETD,      // wifi_oemnetd:   Samsung IOemNetd answered locally
    FIX_AUDIO,        // audio:          everything needed for sound on the host's audio HAL
    FIX_CODECLIST,    // codeclist:      MediaCodecList built in-process
    FIX_DRM,          // drm:            Samsung DRM calls without a drm server
    FIX_RESTORECON,   // restorecon:     app data labelling failures are not fatal
    FIX_NOBUGREPORT,  // no_bugreports:  no dumpstate captures from the guest
    FIX_CAMERA,       // camera:         camera metadata with tags Android 15 does not know
    FIX_SIM,          // sim:            radio HAL interface versions Android 15 telephony understands
    FIX_CREDGUARD,    // credential_guard: the guest can never write the host Weaver / Gatekeeper records
    FIX_FASTOFF,      // fast_screen_off: SurfaceFlinger no longer waits 2.3 s for a missing composer_ext
    FIX_SM_KEEP,      // sm_keep_codes:  do NOT renumber IServiceManager calls (guest is as new as the host)
    FIX_VIBRATION,    // vibration:      IVibrator/default is answered by the host's IVibrator/vibratorfeature
    FIX_XIAOMI,       // xiaomi_hal:     Xiaomi vendor AIDL interfaces (vendor.xiaomi.hardware.*) are answered locally
    FIX_COUNT
};
static const char *const fix_names[FIX_COUNT] = {
    "keystore_guard", "wifi_oemnetd", "audio", "codeclist", "drm", "restorecon", "no_bugreports", "camera", "sim", "credential_guard", "fast_screen_off", "sm_keep_codes", "vibration", "xiaomi_hal",
};

static unsigned fix_mask(void) {
    static int init;
    static unsigned mask;
    if (!init) {
        const char *list = getenv("GSIBOOT_FIXES");
        if (!list) {
            mask = ~0u;
        } else {
            char wrapped[512];
            snprintf(wrapped, sizeof wrapped, ",%s,", list);
            for (int i = 0; i < FIX_COUNT; i++) {
                char needle[48];
                snprintf(needle, sizeof needle, ",%s,", fix_names[i]);
                if (strstr(wrapped, needle)) mask |= 1u << i;
            }
        }
        init = 1;
    }
    return mask;
}
#define FIX_ON(f) ((fix_mask() >> (f)) & 1u)

typedef int (*compare_fn)(const void *self, const void *other);

__attribute__((visibility("default")))
int _ZN7android6Parcel11compareDataERKS0_(void *self, const void *other) {
    static compare_fn real;
    if (!real) real = (compare_fn)dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel11compareDataERKS0_");
    return real ? real(self, other) : -1;
}

// 3. createProcessGroup: an Android 15 libprocessgroup reads its controller map from
//    /dev/cgroup_info/cgroup.rc, which the guest's own init would write at boot. Android
//    17's init no longer writes it, so every call fails and zygote aborts forking
//    system_server ("createProcessGroup failed, kernel missing CONFIG_CGROUP_CPUACCT?").
//    Try the real call; if it fails, log it and let the process run without its own
//    process group (no per-app cgroup limits in the guest, nothing on the host changes).
#include <sys/types.h>
#include <stdbool.h>

typedef int (*create_pg_fn)(uid_t uid, pid_t pid, bool mem_control);

__attribute__((visibility("default")))
int createProcessGroup(uid_t uid, pid_t pid, bool mem_control) {
    static create_pg_fn real;
    if (!real) real = (create_pg_fn)dlsym(RTLD_NEXT, "createProcessGroup");
    int ret = real ? real(uid, pid, mem_control) : -1;
    if (ret != 0) {
        __android_log_print(ANDROID_LOG_WARN, "gsiboot",
                            "createProcessGroup(uid=%d, pid=%d) failed (%d); continuing without a process group",
                            (int)uid, (int)pid, ret);
    }
    return 0;
}

typedef int (*add_service_fn)(void *binder, const char *instance);

__attribute__((visibility("default")))
int AServiceManager_addService(void *binder, const char *instance) {
    static add_service_fn real;
    if (!real) real = (add_service_fn)dlsym(RTLD_NEXT, "AServiceManager_addService");
    int status = real ? real(binder, instance) : -1;
    if (status != 0) {
        __android_log_print(ANDROID_LOG_WARN, "gsiboot",
                            "addService(%s) refused by host servicemanager (status %d); continuing without it",
                            instance ? instance : "(null)", status);
    }
    return 0;
}

// 4. IServiceManager transaction codes. Android 17 inserted getService2/checkService2 into
//    the interface, renumbering every method after getService:
//        A15: getService=1 checkService=2 addService=3 listServices=4 ... getServiceDebugInfo=14
//        A17: getService=1 getService2=2 checkService=3 checkService2=4 addService=5 ... =16
//    Native code in the guest uses the host's libbinder (A17 numbering), but the guest's Java
//    framework has the A15 numbers compiled in, so the host servicemanager read addService
//    as checkService and failed with "Parcel data not fully consumed". Translate the code of
//    transactions that come from the Java runtime (libandroid_runtime) to the context manager.
#include <stdint.h>
#include <stdio.h>
#include <string.h>

typedef int (*transact_fn)(void *self, int32_t handle, uint32_t code, const void *data,
                           void *reply, uint32_t flags);

// True when libandroid_runtime (the Java BinderProxy) is among the next few callers. Frame
// pointers are not reliable in these libraries, so use the unwinder.
#include <unwind.h>
#include <dlfcn.h>

struct unwind_state { int found; int depth; char names[6][40]; };

static _Unwind_Reason_Code unwind_cb(struct _Unwind_Context *ctx, void *arg) {
    struct unwind_state *st = arg;
    uintptr_t pc = _Unwind_GetIP(ctx);
    Dl_info di;
    if (pc && dladdr((void *)pc, &di) && di.dli_fname) {
        const char *base = strrchr(di.dli_fname, '/');
        base = base ? base + 1 : di.dli_fname;
        if (st->depth < 6) { strncpy(st->names[st->depth], base, 39); st->names[st->depth][39] = 0; }
        if (strstr(di.dli_fname, "libandroid_runtime")) st->found = 1;
    }
    if (++st->depth >= 12) return _URC_END_OF_STACK;
    return _URC_NO_REASON;
}

// True only when the transaction comes DIRECTLY from the Java BinderProxy. Observed
// frame stacks (after this hook and BpBinder::transact):
//   Java:    ... > libandroid_runtime (JNI)            -> libandroid_runtime at index 2
//   C++:     ... > AIDL proxy > unified > CppBackendShim -> several libbinder frames,
//                                               libandroid_runtime only 4+ frames up
// The C++ ServiceManager path (CppBackendShim::waitForService called through a JNI
// from the Java framework) therefore also has libandroid_runtime in its history. A
// deep scan mislabelled its getService2 (code 2) as Java-originated and renumbered
// it into checkService (code 3); servicemanager then answered with a bare binder the
// getService2 client could not parse, which surfaced as a bogus PERMISSION_DENIED in
// system_server and killed the boot. Only look at the first few frames.
static int called_from_java_runtime(void) {
    struct unwind_state st;
    memset(&st, 0, sizeof st);
    _Unwind_Backtrace(unwind_cb, &st);
    static int logged;
    if (logged++ < 8)
        __android_log_print(ANDROID_LOG_INFO, "gsiboot", "SM caller java=%d: %s > %s > %s > %s", st.found,
                            st.names[0], st.names[1], st.names[2], st.names[3]);
    for (int i = 1; i <= 3 && i < 6; i++)
        if (strstr(st.names[i], "libandroid_runtime")) return 1;
    return 0;
}

// 7. Host keystore2. The guest shares the host's servicemanager, so its system_server
//    reaches the HOST keystore2, which holds the host's real per-user super keys. On
//    its first boot the guest's LockSettingsService calls initUserSuperKeys(0) there;
//    the host keys cannot be decrypted with the guest's credential, the call fails and
//    the guest system_server dies. Worse, maintenance (onUserRemoved, clearNamespace,
//    deleteAllKeys) and authorization (lock/unlock notifications) calls would act on
//    the host's keys. Never forward those two interfaces: answer every call locally
//    with an OK status followed by zeroes (void methods ignore them; value-returning
//    ones read 0, false, null or an empty array).
//    Samsung's OEM netd extension gets the same treatment: the host netd is Android 17,
//    the guest's SemTrafficStatsMonitor calls IOemNetd.startTrafficStatsController with the
//    Android 15 arguments, netd rejects it ("Parcel data not fully consumed") and the
//    uncaught exception killed system_server as soon as Wi-Fi connected. The extension is
//    optional (Samsung traffic statistics and firewall extras); netd itself stays the host's.
static const struct { const char *name; int fix; } blocked_ifaces[] = {
    { "android.security.maintenance.IKeystoreMaintenance", FIX_KEYSTORE },
    { "android.security.authorization.IKeystoreAuthorization", FIX_KEYSTORE },
    { "com.android.internal.net.IOemNetd", FIX_OEMNETD },
    // HyperOS (Xiaomi) system_server talks to Xiaomi's own vendor HAL interfaces. On a Samsung host the binder behind them is
    // something else (its Wi-Fi extension probes Samsung's supplicant as "ISupplicantXm", gets BAD_VALUE, and the
    // IllegalArgumentException escapes a broadcast receiver and kills system_server). All of them are optional extras, so
    // each call is answered locally as "done, nothing returned".
    { "vendor.xiaomi.hardware.", FIX_XIAOMI },
};

static int utf16_contains(const uint8_t *buf, size_t len, const char *needle) {
    size_t n = strlen(needle);
    if (len < n * 2) return 0;
    for (size_t i = 0; i + n * 2 <= len; i += 2) {
        size_t j = 0;
        while (j < n && buf[i + 2 * j] == (uint8_t)needle[j] && buf[i + 2 * j + 1] == 0) j++;
        if (j == n) return 1;
    }
    return 0;
}

static const char *blocked_interface(const void *parcel) {
    static const uint8_t *(*p_data)(const void *);
    static size_t (*p_size)(const void *);
    if (!p_data) p_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
    if (!p_size) p_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
    if (!p_data || !p_size || !parcel) return NULL;
    const uint8_t *d = p_data(parcel);
    size_t len = p_size(parcel);
    if (!d) return NULL;
    if (len > 256) len = 256;  // the interface token sits at the start
    for (size_t i = 0; i < sizeof blocked_ifaces / sizeof *blocked_ifaces; i++)
        if (FIX_ON(blocked_ifaces[i].fix) && utf16_contains(d, len, blocked_ifaces[i].name)) return blocked_ifaces[i].name;
    return NULL;
}

// Playback events from the guest audioserver. On each Track::start, Android 15's AudioFlinger
// (compiled into /system/bin/audioserver) builds an os::PersistableBundle inline and fills it
// through libbinder. That is the host's Android 17 libbinder, whose PersistableBundle gained
// byte-vector support and changed layout: the first sound played corrupted memory and
// segfaulted audioserver in PersistableBundle::putBoolean, so the guest never had sound.
// The bundle only feeds IAudioManager.portEvent (the playback activity monitor), and
// AudioFlinger skips it when checkService("audio") finds nothing. So in the audioserver
// process, answer a service-manager request for exactly "audio" with NAME_NOT_FOUND.
static int is_audioserver(void) {
    static int cached = -1;
    if (cached < 0) {
        char comm[32] = "";
        FILE *f = fopen("/proc/self/comm", "r");
        if (f) { if (!fgets(comm, sizeof comm, f)) comm[0] = 0; fclose(f); }
        cached = !strncmp(comm, "audioserver", 11);
    }
    return cached;
}

// A String16 in a Parcel: int32 length, then UTF-16 code units and a terminating zero.
static int asks_for_audio_service(const void *parcel) {
    static const uint8_t *(*p_data)(const void *);
    static size_t (*p_size)(const void *);
    if (!p_data) p_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
    if (!p_size) p_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
    if (!p_data || !p_size || !parcel) return 0;
    const uint8_t *d = p_data(parcel);
    size_t len = p_size(parcel);
    if (!d) return 0;
    if (len > 512) len = 512;
    static const uint8_t needle[] = {5, 0, 0, 0, 'a', 0, 'u', 0, 'd', 0, 'i', 0, 'o', 0, 0, 0};
    for (size_t i = 0; i + sizeof needle <= len; i += 4)
        if (!memcmp(d + i, needle, sizeof needle)) return 1;
    return 0;
}

// True when the first 200 bytes of the parcel contain the given ASCII text as UTF-16.
static int parcel_has_utf16(const void *parcel, const char *text) {
    static const uint8_t *(*p_data)(const void *);
    static size_t (*p_size)(const void *);
    if (!p_data) p_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
    if (!p_size) p_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
    if (!p_data || !p_size || !parcel) return 0;
    const uint8_t *d = p_data(parcel);
    size_t len = p_size(parcel);
    if (!d) return 0;
    if (len > 200) len = 200;
    return utf16_contains(d, len, text);
}

// IWeaver read/write(int slotId, ...): the slot is the first argument after the interface token
// (three header ints, then the descriptor as a String16). Returns a pointer to it in the request.
#define WEAVER_OFFSET 8   /* the hardware has 16 slots; the host uses 0 and 1 */
static int32_t *weaver_slot_ptr(const void *parcel) {
    static const uint8_t *(*p_data)(const void *);
    static size_t (*p_size)(const void *);
    if (!p_data) p_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
    if (!p_size) p_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
    if (!p_data || !p_size || !parcel) return NULL;
    uint8_t *d = (uint8_t *)p_data(parcel);
    size_t n = p_size(parcel);
    if (!d || n < 20) return NULL;
    int32_t len;
    memcpy(&len, d + 12, 4);
    if (len < 0 || len > 200) return NULL;
    size_t off = 16 + (((size_t)len + 1) * 2 + 3) / 4 * 4;
    if (off + 4 > n || (off & 3)) return NULL;
    return (int32_t *)(d + off);
}

#ifdef GSI_CRED_FILE_LOG
#define CRED_FILE_LOG(...) do { FILE *lf_ = fopen("/data/local/tmp/gsi_cred.log", "a"); if (lf_) { fprintf(lf_, __VA_ARGS__); fputc(10, lf_); fclose(lf_); } } while (0)
#else
#define CRED_FILE_LOG(...) do { } while (0)
#endif
#define GK_UID_OFFSET 500000   /* the host's fake user ids are 100000 + user id */

// HIDL (hwbinder) IWeaver, the interface the A35's Exynos hardware serves: its parcels start with the interface
// token as a plain C string (37 bytes with the NUL, padded to 40), followed by the slot id. HIDL numbers the methods
// in declaration order: getConfig 1, write 2, read 3. The shift is the same as for the AIDL interface above, and it
// is the only thing between the guest's first boot and the host's slot 0 and 1.
static const char hidl_weaver_token[] = "android.hardware.weaver@1.0::IWeaver";
__attribute__((visibility("default")))
int _ZN7android8hardware14IPCThreadState8transactEijRKNS0_6ParcelEPS2_j(void *self, int32_t handle, uint32_t code,
                                                                       const void *data, void *reply, uint32_t flags) {
    static transact_fn real;
    if (!real) real = (transact_fn)dlsym(RTLD_NEXT, "_ZN7android8hardware14IPCThreadState8transactEijRKNS0_6ParcelEPS2_j");
    uint32_t *slot = NULL, slot_orig = 0;
    if (handle != 0 && FIX_ON(FIX_CREDGUARD) && (code == 2 || code == 3)) {
        static const uint8_t *(*p_data)(const void *);
        static size_t (*p_size)(const void *);
        if (!p_data) p_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android8hardware6Parcel4dataEv");
        if (!p_size) p_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android8hardware6Parcel8dataSizeEv");
        if (p_data && p_size && data) {
            uint8_t *d = (uint8_t *)p_data(data);
            size_t n = p_size(data);
            if (d && n >= 44 && !memcmp(d, hidl_weaver_token, sizeof hidl_weaver_token)) {
                slot = (uint32_t *)(d + 40);
                slot_orig = *slot;
                if (slot_orig < 1000) {
                    *slot = slot_orig + WEAVER_OFFSET;
                    static int logged;
                    if (logged++ < 6)
                        __android_log_print(ANDROID_LOG_INFO, "gsiboot", "credential_guard: HIDL weaver %s slot %u sent as %u",
                                            code == 2 ? "write" : "read", slot_orig, *slot);
                    CRED_FILE_LOG("HIDL weaver %s slot %u sent as %u", code == 2 ? "write" : "read", slot_orig, *slot);
                } else {
                    slot = NULL;
                }
            }
        }
    }
    int ret = real ? real(self, handle, code, data, reply, flags) : -1;
    if (slot) *slot = slot_orig;
    return ret;
}

__attribute__((visibility("default")))
int _ZN7android14IPCThreadState8transactEijRKNS_6ParcelEPS1_j(void *self, int32_t handle, uint32_t code,
                                                              const void *data, void *reply, uint32_t flags) {
    static transact_fn real;
    if (!real) real = (transact_fn)dlsym(RTLD_NEXT, "_ZN7android14IPCThreadState8transactEijRKNS_6ParcelEPS1_j");
    if (handle == 0 && FIX_ON(FIX_AUDIO) && is_audioserver() && asks_for_audio_service(data)) {
        static int logged;
        if (!logged++)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "audioserver: lookup of the \"audio\" service answered as not found (playback events off)");
        return -2;  // NAME_NOT_FOUND: checkService() returns null and AudioFlinger skips its events
    }
    // [credential_guard] The guest talks to the HOST's lock-screen hardware. The guest's first boot
    // creates its default lock record in the first free Weaver slot, slot 0, which is one of the
    // host's own (the host keeps slots 0 and 1 for its pattern): the host record was overwritten
    // once, and refusing the write instead crashed the guest's system_server on a fresh image
    // ("Fail to enroll user password under weaver 0"). So every guest Weaver slot is shifted up by
    // WEAVER_OFFSET (read and write), and getConfig reports that many slots fewer. Gatekeeper
    // deleteUser / deleteAllUsers would clear host records and are refused.
    //   IWeaver: getConfig 1, read 2, write 3.   IGatekeeper: enroll 1, verify 2, deleteUser 3,
    //   deleteAllUsers 4.
    if (handle != 0 && FIX_ON(FIX_CREDGUARD) && !(flags & 1) && reply &&
        ((code == 3 || code == 4) && parcel_has_utf16(data, "android.hardware.gatekeeper.IGatekeeper"))) {
        static int (*w32)(void *, int32_t);
        static void (*set_pos)(void *, size_t);
        static int (*set_size)(void *, size_t);
        if (!w32) w32 = (int (*)(void *, int32_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel10writeInt32Ei");
        if (!set_pos) set_pos = (void (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel15setDataPositionEm");
        if (!set_size) set_size = (int (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel11setDataSizeEm");
        if (w32 && set_pos && set_size) {
            static int logged;
            if (logged++ < 20)
                __android_log_print(ANDROID_LOG_WARN, "gsiboot", "credential_guard: refused host credential write (code %u)", code);
            set_size(reply, 0);
            w32(reply, -8);  // EX_SERVICE_SPECIFIC
            w32(reply, -1);  // null message
            w32(reply, 0);   // empty remote stack trace header
            w32(reply, 1);   // service specific error: failure
            set_pos(reply, 0);
            return 0;
        }
    }
    if (handle != 0) {
        const char *iface = blocked_interface(data);
        if (iface) {
            static int logged;
            if (logged++ < 40)
                __android_log_print(ANDROID_LOG_WARN, "gsiboot", "answered locally, not by the host: %s code %u", iface, code);
            if (!(flags & 1 /* FLAG_ONEWAY */) && reply) {
                static int (*write_i32)(void *, int32_t);
                if (!write_i32) write_i32 = (int (*)(void *, int32_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel10writeInt32Ei");
                static void (*set_pos)(void *, size_t);
                if (!set_pos) set_pos = (void (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel15setDataPositionEm");
                if (write_i32) for (int i = 0; i < 4; i++) write_i32(reply, 0);
                if (set_pos) set_pos(reply, 0);
            }
            return 0;
        }
    }
    int32_t *wslot = NULL, wslot_orig = 0;
    int weaver_cfg = 0;
    if (handle != 0 && FIX_ON(FIX_CREDGUARD) && code >= 1 && code <= 3 && parcel_has_utf16(data, "android.hardware.weaver.IWeaver")) {
        if (code == 1) {
            weaver_cfg = 1;
        } else if ((wslot = weaver_slot_ptr(data)) != NULL) {
            wslot_orig = *wslot;
            if (wslot_orig >= 0 && wslot_orig < 1000) *wslot = wslot_orig + WEAVER_OFFSET;
            else wslot = NULL;
        }
    }
    // IGateKeeperService (the host's gatekeeperd, shared servicemanager): every call starts with the user id.
    // The guest's LockSettings enrolls its synthetic password under the same fake user id as the host's own
    // (100000 + user), which replaces the host's record in the secure hardware: the host's correct pattern then
    // fails verification with a Gatekeeper error although Weaver accepts it. So the guest's ids live far away.
    //   IGateKeeperService: enroll 1, verify 2, verifyChallenge 3, getSecureUserId 4, clearSecureUserId 5.
    int32_t *gkuid = NULL, gkuid_orig = 0;
    if (handle != 0 && FIX_ON(FIX_CREDGUARD) && code >= 1 && code <= 5 &&
        parcel_has_utf16(data, "android.service.gatekeeper.IGateKeeperService") && (gkuid = weaver_slot_ptr(data)) != NULL) {
        gkuid_orig = *gkuid;
        if (gkuid_orig >= 0 && gkuid_orig < GK_UID_OFFSET) {
            *gkuid = gkuid_orig + GK_UID_OFFSET;
            static int logged;
            if (logged++ < 6)
                __android_log_print(ANDROID_LOG_INFO, "gsiboot", "credential_guard: gatekeeper call %u for user id %d sent as %d", code, gkuid_orig, *gkuid);
            CRED_FILE_LOG("gatekeeper call %u for user id %d sent as %d", code, gkuid_orig, *gkuid);
        } else {
            gkuid = NULL;
        }
    }
    uint32_t sent = code;
    if (!FIX_ON(FIX_SM_KEEP) && handle == 0 && code >= 2 && code <= 14 && called_from_java_runtime())
        sent = code == 2 ? 3 : code + 2;
    int ret = real ? real(self, handle, code == sent ? code : sent, data, reply, flags) : -1;
    if (wslot) *wslot = wslot_orig;  // the request parcel may be sent again
    if (gkuid) *gkuid = gkuid_orig;
    if (weaver_cfg && ret == 0 && reply && !(flags & 1)) {
        static const uint8_t *(*r_data)(const void *);
        static size_t (*r_size)(const void *);
        static int (*w32)(void *, int32_t);
        static void (*set_pos)(void *, size_t);
        static int (*set_size)(void *, size_t);
        if (!r_data) r_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
        if (!r_size) r_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
        if (!w32) w32 = (int (*)(void *, int32_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel10writeInt32Ei");
        if (!set_pos) set_pos = (void (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel15setDataPositionEm");
        if (!set_size) set_size = (int (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel11setDataSizeEm");
        if (r_data && r_size && w32 && set_pos && set_size && r_size(reply) >= 24) {
            int32_t v[6];
            // exception code, "parcelable present" flag, parcelable size, slots, keySize, valueSize
            memcpy(v, r_data(reply), sizeof v);
            if (v[0] == 0 && v[1] == 1 && v[2] == 16 && v[3] > WEAVER_OFFSET + 2) {
                static int logged;
                if (logged++ < 2)
                    __android_log_print(ANDROID_LOG_INFO, "gsiboot", "credential_guard: weaver slots %d reported as %d (guest uses slots %d and up)", v[3], v[3] - WEAVER_OFFSET, WEAVER_OFFSET);
                set_size(reply, 0);
                w32(reply, 0); w32(reply, 1); w32(reply, 16); w32(reply, v[3] - WEAVER_OFFSET); w32(reply, v[4]); w32(reply, v[5]);
                set_pos(reply, 0);
            }
        }
    }
    // [sim] Android 15 telephony reads each radio HAL's AIDL version with getInterfaceVersion
    // (Java meta transaction 0x00ffffff, NDK 0x00fffffe) and falls back to "HAL version -1.-1" for versions it does
    // not know. The host's radio HAL is newer (IRadioNetwork v3 and up), so every service
    // looked like an ancient HAL: "iccIOForApp not supported on service SIM < 1.4", no SIM,
    // no operator, no mobile data. The newer HAL is a superset of version 2, so tell the
    // framework 2.
    if (ret == 0 && handle != 0 && (code == 0x00ffffff || code == 0x00fffffe) && reply && !(flags & 1) && FIX_ON(FIX_SIM) &&
        parcel_has_utf16(data, "android.hardware.radio.")) {
        static const uint8_t *(*r_data)(const void *);
        static size_t (*r_size)(const void *);
        if (!r_data) r_data = (const uint8_t *(*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel4dataEv");
        if (!r_size) r_size = (size_t (*)(const void *))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel8dataSizeEv");
        if (r_data && r_size && r_size(reply) >= 8) {
            const int32_t *w = (const int32_t *)(r_data(reply));
            if (w[0] == 0 && w[1] > 2) {
                static int logged;
                if (logged++ < 20)
                    __android_log_print(ANDROID_LOG_INFO, "gsiboot", "radio HAL interface version %d reported as 2", w[1]);
                // The reply data lives in the read-only binder mapping: writing into it
                // crashed com.android.phone with SEGV_ACCERR. Build a fresh reply instead.
                static int (*set_size)(void *, size_t);
                static int (*w32)(void *, int32_t);
                static void (*set_pos)(void *, size_t);
                if (!set_size) set_size = (int (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel11setDataSizeEm");
                if (!w32) w32 = (int (*)(void *, int32_t))dlsym(RTLD_DEFAULT, "_ZN7android6Parcel10writeInt32Ei");
                if (!set_pos) set_pos = (void (*)(void *, size_t))dlsym(RTLD_DEFAULT, "_ZNK7android6Parcel15setDataPositionEm");
                if (set_size && w32 && set_pos) {
                    set_size(reply, 0);
                    w32(reply, 0);
                    w32(reply, 2);
                    set_pos(reply, 0);
                }
            }
        }
    }
    if (handle == 0 && sent != code) {
        static int logged;
        if (logged++ < 30)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "IServiceManager code %u -> %u (ret %d)", code, sent, ret);
    }
    return ret;
}

// 5. The host kernel is newer than the guest. uname -r carries an "androidNN-..."
//    GKI tag, and the guest's Android 15 libvintf aborts system_server mapping that
//    tag to an FCM level: "Convert Android 16 to level '' goes out of bounds. Fix by
//    editing RuntimeInfo::gkiAndroidReleaseToLevel". All guest processes run from
//    the preloaded zygote, so interpose uname() and present the kernel as an
//    android15 GKI kernel. "16" and "15" are the same length, so the utsname
//    buffer layout is untouched.
#include <sys/utsname.h>

int uname(struct utsname *u) {
    static int (*real_uname)(struct utsname *);
    if (!real_uname) real_uname = (int (*)(struct utsname *))dlsym(RTLD_NEXT, "uname");
    int ret = real_uname ? real_uname(u) : -1;
    if (ret == 0) {
        char *p = strstr(u->release, "-android");
        if (p) {
            char *digits = p + 8;
            int v = atoi(digits);
            if (v > 15 && isdigit((unsigned char)digits[0]) && isdigit((unsigned char)digits[1])) {
                char before[64];
                strncpy(before, u->release, sizeof before - 1);
                before[sizeof before - 1] = 0;
                digits[0] = '1';
                digits[1] = '5';
                static int logged;
                if (logged++ < 3)
                    __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                                        "uname release %s presented to guest as %s", before, u->release);
            }
        }
    }
    return ret;
}

// 6. sys.shutdown.requested / sys.powerctl. About 12 s into the guest system_server's
//    boot something sets one of these; the host init, which owns the shared property
//    area, then shuts services down (audioserver and the guest's untracked process
//    groups) and the guest dies. Block both and log who asked, with a native backtrace
//    plus the value, so the caller can be neutralised properly. Every other property
//    passes through untouched.
#include <sys/system_properties.h>
#include <unistd.h>

struct bt_state { uintptr_t pcs[20]; int n; };

static _Unwind_Reason_Code bt_cb(struct _Unwind_Context *ctx, void *arg) {
    struct bt_state *st = arg;
    uintptr_t pc = _Unwind_GetIP(ctx);
    if (pc && st->n < 20) st->pcs[st->n++] = pc;
    return st->n >= 20 ? _URC_END_OF_STACK : _URC_NO_REASON;
}

static void log_blocked_property(const char *key, const char *value) {
    char comm[64] = "?", thread[32] = "?";
    FILE *f = fopen("/proc/self/cmdline", "r");
    if (f) { size_t n = fread(comm, 1, sizeof comm - 1, f); comm[n] = 0; fclose(f); }
    f = fopen("/proc/thread-self/comm", "r");
    if (f) { size_t n = fread(thread, 1, sizeof thread - 1, f); thread[n] = 0; fclose(f); }
    for (char *p = thread; *p; p++) if (*p == '\n') *p = 0;
    __android_log_print(ANDROID_LOG_WARN, "gsiboot", "BLOCKED setprop %s=%s (pid %d %s, thread %s)",
                        key, value ? value : "(null)", (int)getpid(), comm, thread);
    struct bt_state st;
    memset(&st, 0, sizeof st);
    _Unwind_Backtrace(bt_cb, &st);
    for (int i = 0; i < st.n; i++) {
        Dl_info di;
        if (dladdr((void *)st.pcs[i], &di) && di.dli_fname) {
            const char *base = strrchr(di.dli_fname, '/');
            base = base ? base + 1 : di.dli_fname;
            __android_log_print(ANDROID_LOG_WARN, "gsiboot", "  #%02d %s!%s+0x%lx", i, base,
                                di.dli_sname ? di.dli_sname : "?",
                                (unsigned long)(st.pcs[i] - (uintptr_t)(di.dli_saddr ? di.dli_saddr : di.dli_fbase)));
        } else {
            __android_log_print(ANDROID_LOG_WARN, "gsiboot", "  #%02d %p", i, (void *)st.pcs[i]);
        }
    }
}

__attribute__((visibility("default")))
int __system_property_set(const char *key, const char *value) {
    static int (*real_set)(const char *, const char *);
    if (key && (!strcmp(key, "sys.shutdown.requested") || !strcmp(key, "sys.powerctl"))) {
        log_blocked_property(key, value);
        return 0;
    }
    // Samsung's vold asks its PDP (personal data protection) daemon to unlock the CE key by setting
    // sys.pdp.action=cekeyunlock, and treats a failed set as fatal ("[PDP]!Can not Set cekeyunlock"):
    // user 0 then never unlocks and every app that needs credential-protected storage crashes. The
    // host has no PDP daemon and the guest's /data is not FBE, so there is nothing to unlock: succeed.
    if (key && !strcmp(key, "sys.pdp.action")) {
        static int logged;
        if (logged++ < 5)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "sys.pdp.action=%s accepted without a PDP daemon", value ? value : "");
        return 0;
    }
    // Bug reports. Samsung's crash handling in the guest's system_server starts a full
    // dumpstate capture for every crash ("cancel previous dumpstate, and start new one").
    // The property area is shared, so the HOST's init runs it, and with apps crash-looping
    // the captures ran back to back and kept the CPU above 100 C. The guest gets none.
    if (FIX_ON(FIX_NOBUGREPORT) && key && value && (!strcmp(key, "ctl.start") || !strcmp(key, "ctl.restart")) &&
        (!strncmp(value, "dumpstate", 9) || !strncmp(value, "bugreport", 9))) {
        static int logged;
        if (logged++ < 3)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "blocked %s=%s (no bug reports from the guest)", key, value);
        return 0;
    }
    if (!real_set) real_set = (int (*)(const char *, const char *))dlsym(RTLD_NEXT, "__system_property_set");
    return real_set ? real_set(key, value) : -1;
}

// 7b. reboot(2). Blocking sys.powerctl is not enough: PowerManagerService and the rollback
//    machinery reboot through android_reboot()/reboot(2), a syscall that never touches a
//    property. A guest system_server that decides to roll back a staged install shut the
//    phone down in the middle of a session (kernel log: "reboot reason: Rollback staged
//    install"). The guest has no business rebooting the phone at any time - the user's
//    return goes through the app or gsi_return.sh - so refuse it and say who asked.
#include <errno.h>
#include <sys/reboot.h>

__attribute__((visibility("default")))
int reboot(int cmd) {
    __android_log_print(ANDROID_LOG_WARN, "gsiboot", "BLOCKED reboot(%d) from pid %d (the guest cannot reboot the host)",
                        cmd, (int)getpid());
    errno = EPERM;
    return -1;
}

// libcutils wraps the same call; block it too, because it is the one system_server uses.
__attribute__((visibility("default")))
int android_reboot(unsigned cmd, int flags, const char *arg) {
    __android_log_print(ANDROID_LOG_WARN, "gsiboot", "BLOCKED android_reboot(%u, %d, %s) from pid %d",
                        cmd, flags, arg ? arg : "(null)", (int)getpid());
    errno = EPERM;
    return -1;
}

// 7c. /proc/sysrq-trigger. Writing 'c' there is an unconditional kernel panic, and on this
//    MediaTek kernel a panic becomes a WARM RESET of the phone (boot reason
//    kernel_panic,sysrq_trigwarmd_crash): the session and the temporary root are gone, and
//    with them every bit of evidence about what asked for it. The guest shares the host's
//    kernel, so it has no business panicking it; refuse the write and name the caller
//    (comm, pid and thread) so the request can be neutralised at its source.
static int gsi_block_sysrq(const char *path, int flags) {
    if (!path || strncmp(path, "/proc/sysrq-trigger", 19)) return 0;
    if (!(flags & (O_WRONLY | O_RDWR))) return 0;   // reads are harmless
    char comm[64] = "?", thread[32] = "?";
    FILE *f = fopen("/proc/self/cmdline", "r");
    if (f) { size_t n = fread(comm, 1, sizeof comm - 1, f); comm[n] = 0; fclose(f); }
    f = fopen("/proc/thread-self/comm", "r");
    if (f) { size_t n = fread(thread, 1, sizeof thread - 1, f); thread[n] = 0; fclose(f); }
    for (char *p = thread; *p; p++) if (*p == '\n') *p = 0;
    __android_log_print(ANDROID_LOG_WARN, "gsiboot",
                        "BLOCKED open of /proc/sysrq-trigger for writing (pid %d %s, thread %s) - a panic here would reset the phone",
                        (int)getpid(), comm, thread);
    errno = EPERM;
    return 1;
}

#define GSI_OPEN_WRAPPER(name)                                                              \
    __attribute__((visibility("default"))) int name(const char *path, int flags, ...) {      \
        mode_t mode = 0;                                                                    \
        if (flags & O_CREAT) { va_list ap; va_start(ap, flags); mode = va_arg(ap, int); va_end(ap); } \
        if (gsi_block_sysrq(path, flags)) return -1;                                         \
        static int (*real)(const char *, int, ...);                                          \
        if (!real) real = (int (*)(const char *, int, ...))dlsym(RTLD_NEXT, #name);           \
        return real ? real(path, flags, mode) : -1;                                          \
    }

#define GSI_OPENAT_WRAPPER(name)                                                            \
    __attribute__((visibility("default"))) int name(int dirfd, const char *path, int flags, ...) { \
        mode_t mode = 0;                                                                    \
        if (flags & O_CREAT) { va_list ap; va_start(ap, flags); mode = va_arg(ap, int); va_end(ap); } \
        if (gsi_block_sysrq(path, flags)) return -1;                                          \
        static int (*real)(int, const char *, int, ...);                                      \
        if (!real) real = (int (*)(int, const char *, int, ...))dlsym(RTLD_NEXT, #name);        \
        return real ? real(dirfd, path, flags, mode) : -1;                                     \
    }

GSI_OPEN_WRAPPER(open)
GSI_OPEN_WRAPPER(open64)
GSI_OPENAT_WRAPPER(openat)
GSI_OPENAT_WRAPPER(openat64)

// 8. Sound trigger capture state. system_server's ExternalCaptureStateTracker asks the
//    audio policy service to report capture state changes. The host's Android 17
//    audioserver cannot parse the guest's Android 15 request ("Attempt to read or write
//    from protected data in Parcel"); the guest reads the failure as "Audio policy
//    service died" and reconnects at once, forever. Every attempt leaks, and system_server
//    grew to 8 GB and was OOM-killed about 90 s into the boot. Report success without
//    asking the host: the guest then simply never hears of external audio capture.
__attribute__((visibility("default")))
int _ZN7android11AudioSystem40registerSoundTriggerCaptureStateListenerERKNS_2spINS0_20CaptureStateListenerEEE(
        const void *listener) {
    if (!FIX_ON(FIX_AUDIO)) {
        static int (*real)(const void *);
        if (!real) real = (int (*)(const void *))dlsym(RTLD_NEXT, "_ZN7android11AudioSystem40registerSoundTriggerCaptureStateListenerERKNS_2spINS0_20CaptureStateListenerEEE");
        return real ? real(listener) : 0;
    }
    static int logged;
    if (!logged++)
        __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                            "registerSoundTriggerCaptureStateListener answered locally (host audioserver speaks a newer AIDL)");
    return 0;
}

// 9. Media codec list. MediaCodecList::getInstance() asks the media.player service for
//    its codec list. That is the HOST's Android 17 mediaserver, whose MediaCodecInfo
//    parcel layout differs: the guest's Android 15 MediaCodecInfo::FromParcel reads a
//    garbage count and appends strings without end. system_server grew by about
//    700 MB/s (SoundPool's decoder threads and StorageManagerService both load the
//    list) until the kernel OOM-killed it, and the phone ran hot. getInstance() already
//    falls back to a list built in-process when there is no remote one, so go there
//    directly. The function returns an sp<> through x8, so this is a tail call that
//    keeps x8 and the return address intact.
__attribute__((visibility("hidden"), used))
void *gsiboot_codeclist_target(void) {
    static void *target;
    if (!target) {
        if (FIX_ON(FIX_CODECLIST)) target = dlsym(RTLD_DEFAULT, "_ZN7android14MediaCodecList16getLocalInstanceEv");
        if (target)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                                "MediaCodecList built in-process (host media.player speaks a newer parcel format)");
        else
            target = dlsym(RTLD_NEXT, "_ZN7android14MediaCodecList11getInstanceEv");
    }
    return target;
}

__attribute__((naked, visibility("default")))
void _ZN7android14MediaCodecList11getInstanceEv(void) {
    __asm__ volatile(
        "stp x29, x30, [sp, #-16]!\n"
        "mov x29, sp\n"
        "stp x8, x9, [sp, #-16]!\n"
        "bl gsiboot_codeclist_target\n"
        "mov x16, x0\n"
        "ldp x8, x9, [sp], #16\n"
        "ldp x29, x30, [sp], #16\n"
        "br x16\n");
}

// 10. Audio HAL vendor extension. The vendor manifest declares
//     android.media.audio.IHalAdapterVendorExtension/default, but on this Samsung build
//     the HOST's audioserver serves it in-process, and the host audioserver is stopped
//     while the guest's runs. The guest audioserver sees the declaration and waits for
//     the service forever, so media.audio_policy never appears and AudioService blocks
//     system_server's main thread until its watchdog kills it. The extension is optional
//     (vendor parameters only): report it as not declared.
__attribute__((visibility("default")))
// [vibration] The phone's vibrator HAL is registered as ".../IVibrator/vibratorfeature" (a vendor instance name,
// declared in the host's VINTF manifest); the guest's VibratorManagerService asks for ".../IVibrator/default",
// which the host servicemanager neither knows nor lets anyone register. Answer the lookup from the real instance.
static const char *vib_alias(const char *name) {
    if (name && FIX_ON(FIX_VIBRATION) && !strcmp(name, "android.hardware.vibrator.IVibrator/default"))
        return "android.hardware.vibrator.IVibrator/vibratorfeature";
    return name;
}
__attribute__((visibility("default")))
void *AServiceManager_checkService(const char *instance) {
    static void *(*real)(const char *);
    if (!real) real = (void *(*)(const char *))dlsym(RTLD_NEXT, "AServiceManager_checkService");
    return real ? real(vib_alias(instance)) : NULL;
}
__attribute__((visibility("default")))
void *AServiceManager_getService(const char *instance) {
    static void *(*real)(const char *);
    if (!real) real = (void *(*)(const char *))dlsym(RTLD_NEXT, "AServiceManager_getService");
    return real ? real(vib_alias(instance)) : NULL;
}

bool AServiceManager_isDeclared(const char *instance) {
    static bool (*real)(const char *);
    instance = vib_alias(instance);
    if (FIX_ON(FIX_AUDIO) && instance && !strcmp(instance, "android.media.audio.IHalAdapterVendorExtension/default")) {
        static int logged;
        if (!logged++)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "%s reported as not declared (served by the stopped host audioserver)", instance);
        return false;
    }
    if (!real) real = (bool (*)(const char *))dlsym(RTLD_NEXT, "AServiceManager_isDeclared");
    return real ? real(instance) : false;
}

//     libaudiohal@aidl does not ask isDeclared; it calls waitForService for the
//     extension directly, so answer that too (no binder: the extension is absent).
__attribute__((visibility("default")))
void *AServiceManager_waitForService(const char *instance) {
    static void *(*real)(const char *);
    instance = vib_alias(instance);
    if (FIX_ON(FIX_AUDIO) && instance && !strcmp(instance, "android.media.audio.IHalAdapterVendorExtension/default")) {
        static int logged;
        if (!logged++)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "waitForService(%s) answered with no binder", instance);
        return NULL;
    }
    if (!real) real = (void *(*)(const char *))dlsym(RTLD_NEXT, "AServiceManager_waitForService");
    return real ? real(instance) : NULL;
}

// 11. SELinux labels for app data. The guest installd labels each app's data dir from
//     the guest's seapp_contexts, but the kernel runs the HOST's policy, where those
//     lookups fail ("pkgdir_selabel_lookup: Error looking up context"). installd then
//     reports "Failed to restorecon /data/data/<pkg>" and createAppData fails, so apps,
//     the setup wizard first, have no data dirs. SELinux is permissive for the whole
//     guest session, so labels do not decide access: try the real call, and report
//     success when it fails.
__attribute__((visibility("default")))
int selinux_android_restorecon_pkgdir(const char *pkgdir, const char *seinfo, uid_t uid, unsigned int flags) {
    static int (*real)(const char *, const char *, uid_t, unsigned int);
    if (!real) real = (int (*)(const char *, const char *, uid_t, unsigned int))dlsym(RTLD_NEXT, "selinux_android_restorecon_pkgdir");
    int ret = real ? real(pkgdir, seinfo, uid, flags) : -1;
    if (!FIX_ON(FIX_RESTORECON)) return ret;
    if (ret != 0) {
        static int logged;
        if (logged++ < 5)
            __android_log_print(ANDROID_LOG_WARN, "gsiboot", "restorecon_pkgdir(%s) failed (%d); SELinux is permissive, continuing",
                                pkgdir ? pkgdir : "(null)", ret);
    }
    return 0;
}

__attribute__((visibility("default")))
int selinux_android_restorecon(const char *file, unsigned int flags) {
    static int (*real)(const char *, unsigned int);
    if (!real) real = (int (*)(const char *, unsigned int))dlsym(RTLD_NEXT, "selinux_android_restorecon");
    int ret = real ? real(file, flags) : -1;
    if (!FIX_ON(FIX_RESTORECON)) return ret;
    if (ret != 0) {
        static int logged;
        if (logged++ < 5)
            __android_log_print(ANDROID_LOG_WARN, "gsiboot", "restorecon(%s) failed (%d); SELinux is permissive, continuing",
                                file ? file : "(null)", ret);
    }
    return 0;
}

// 12. DRM. The host runs no drmserver. DrmManagerClientImpl::create() then falls back to
//     its no-op client, but Samsung's saveSRL and saveIMEI (called by DrmEventService
//     right after BOOT_COMPLETED) go straight to the real implementation, which
//     dereferences the missing service and segfaults system_server. Those two are the
//     only Impl methods the JNI calls directly; answer them with a DRM error.
static int drm_service_present(void) {
    static void **(*get_service)(void);
    if (!get_service) get_service = (void **(*)(void))dlsym(RTLD_DEFAULT, "_ZN7android20DrmManagerClientImpl20getDrmManagerServiceEv");
    void **svc = get_service ? get_service() : NULL;  // const sp<IDrmManagerService>&
    return svc && *svc;
}

#define DRM_SAVE_GUARD(sym, what)                                                                                     \
    __attribute__((visibility("default"))) int sym(void *self, const void *arg) {                                     \
        static int (*real)(void *, const void *);                                                                     \
        if (!real) real = (int (*)(void *, const void *))dlsym(RTLD_NEXT, #sym);                                      \
        if (real && !FIX_ON(FIX_DRM)) return real(self, arg);                                                         \
        if (!real || !drm_service_present()) {                                                                        \
            static int logged;                                                                                        \
            if (!logged++)                                                                                            \
                __android_log_print(ANDROID_LOG_INFO, "gsiboot", "DRM " what " skipped: no drm service on the host"); \
            return -2000; /* DRM_ERROR_UNKNOWN */                                                                     \
        }                                                                                                             \
        return real(self, arg);                                                                                       \
    }

DRM_SAVE_GUARD(_ZN7android20DrmManagerClientImpl7saveSRLERKNS_7String8E, "saveSRL")
DRM_SAVE_GUARD(_ZN7android20DrmManagerClientImpl8saveIMEIERKNS_7String8E, "saveIMEI")

// 13. Audio device types. The guest's audio policy builds its routing configuration from
//     the host's Android 17 audio HAL, which reports at least one device type Android 15
//     does not know. aidl2legacy_AudioDeviceDescription_audio_devices_t then fails, the
//     whole configuration conversion fails ("APM_Config: loadFromAidl Failed"), no
//     AudioPolicyManager is created and nothing is ever routed: no sound at all. Let an
//     unknown device type convert to AUDIO_DEVICE_NONE so only that one device is lost,
//     and log the type. Both the cpp and the ndk variants of the conversion are covered.
//     The function returns base::expected<audio_devices_t, status_t>: a 4-byte value and
//     a one-byte variant index (0 = value) at offset 4, returned in x0.
static uint64_t audio_device_type_fallback(uint64_t r, const void *desc, size_t type_off, const char *which) {
    if (!FIX_ON(FIX_AUDIO) || ((r >> 32) & 0xff) == 0) return r;
    static int logged;
    if (logged++ < 10)
        __android_log_print(ANDROID_LOG_WARN, "gsiboot", "unknown audio device type %d (%s conversion); using AUDIO_DEVICE_NONE",
                            *(const int32_t *)((const char *)desc + type_off), which);
    return 0;  // value AUDIO_DEVICE_NONE, index 0
}

// cpp parcelables derive from android::Parcelable, so a vtable pointer precedes the type.
__attribute__((visibility("default")))
uint64_t _ZN7android50aidl2legacy_AudioDeviceDescription_audio_devices_tERKNS_5media5audio6common22AudioDeviceDescriptionE(const void *desc) {
    static uint64_t (*real)(const void *);
    if (!real) real = (uint64_t (*)(const void *))dlsym(RTLD_NEXT, "_ZN7android50aidl2legacy_AudioDeviceDescription_audio_devices_tERKNS_5media5audio6common22AudioDeviceDescriptionE");
    return real ? audio_device_type_fallback(real(desc), desc, 8, "cpp") : 0;
}

// ndk parcelables are plain structs: the type comes first.
__attribute__((visibility("default")))
uint64_t _ZN4aidl7android50aidl2legacy_AudioDeviceDescription_audio_devices_tERKNS0_5media5audio6common22AudioDeviceDescriptionE(const void *desc) {
    static uint64_t (*real)(const void *);
    if (!real) real = (uint64_t (*)(const void *))dlsym(RTLD_NEXT, "_ZN4aidl7android50aidl2legacy_AudioDeviceDescription_audio_devices_tERKNS0_5media5audio6common22AudioDeviceDescriptionE");
    return real ? audio_device_type_fallback(real(desc), desc, 0, "ndk") : 0;
}

//     The device type alone is not the problem: aidl2legacy_AudioDevice_audio_device
//     (type plus address) is what fails, most likely on an address kind Android 15 does
//     not know. When it fails, convert just the type and leave the address empty. cpp
//     layout of media::audio::common::AudioDevice: vtable, then AudioDeviceDescription
//     type at +8 (vtable, int32 type, std::string connection), then the address.
typedef uint64_t (*desc_conv_fn)(const void *);

static int audio_device_retry_type(int ret, const void *aidl, int32_t *legacy_type, const char *which) {
    if (ret == 0 || !FIX_ON(FIX_AUDIO) || !aidl || !legacy_type) return ret;
    static desc_conv_fn desc;
    if (!desc) desc = (desc_conv_fn)dlsym(RTLD_DEFAULT, "_ZN7android50aidl2legacy_AudioDeviceDescription_audio_devices_tERKNS_5media5audio6common22AudioDeviceDescriptionE");
    uint64_t r = desc ? desc((const char *)aidl + 8) : (1ULL << 32);
    static int logged;
    if (logged++ < 10)
        __android_log_print(ANDROID_LOG_WARN, "gsiboot", "audio device (%s) conversion failed (%d), type %d -> %s", which, ret,
                            *(const int32_t *)((const char *)aidl + 16), ((r >> 32) & 0xff) ? "unknown too" : "kept, address dropped");
    if ((r >> 32) & 0xff) return ret;
    *legacy_type = (int32_t)(uint32_t)r;
    return 0;
}

#define AUDIO_DEVICE_CONV(sym, addr_type, clear_addr, which)                                         \
    __attribute__((visibility("default"))) int sym(const void *aidl, int32_t *legacy_type, addr_type a) { \
        static int (*real)(const void *, int32_t *, addr_type);                                       \
        if (!real) real = (int (*)(const void *, int32_t *, addr_type))dlsym(RTLD_NEXT, #sym);        \
        int ret = real ? real(aidl, legacy_type, a) : -22;                                            \
        int fixed = audio_device_retry_type(ret, aidl, legacy_type, which);                           \
        if (fixed == 0 && ret != 0) { clear_addr; }                                                   \
        return fixed;                                                                                 \
    }

AUDIO_DEVICE_CONV(_ZN7android36aidl2legacy_AudioDevice_audio_deviceERKNS_5media5audio6common11AudioDeviceEP15audio_devices_tPc,
                  char *, if (a) a[0] = 0, "char*")
AUDIO_DEVICE_CONV(_ZN7android36aidl2legacy_AudioDevice_audio_deviceERKNS_5media5audio6common11AudioDeviceEP15audio_devices_tPNSt3__112basic_stringIcNS8_11char_traitsIcEENS8_9allocatorIcEEEE,
                  void *, (void)a, "std::string")
AUDIO_DEVICE_CONV(_ZN7android36aidl2legacy_AudioDevice_audio_deviceERKNS_5media5audio6common11AudioDeviceEP15audio_devices_tPNS_7String8E,
                  void *, (void)a, "String8")

//     The device that actually breaks it: the host HAL declares an FM tuner input as
//     AudioDeviceDescription{IN_FM_TUNER, ""}, which this Android 15 build has no legacy
//     mapping for ("no legacy audio_devices_t found ... IN_FM_TUNER"), and the call that
//     fails is internal to the conversion library. Hook the entry point the audio policy
//     uses for every HAL port, aidl2legacy_AudioPort_audio_port_v7, and before it runs
//     relabel an FM tuner device in the port as a TV tuner input, a type the guest maps.
//     FM capture is not usable on this phone anyway. The function returns a large struct
//     through x8, so the hook is a trampoline that keeps x0, x1 and x8 for the real call.
#define AUDIO_DEVICE_TYPE_IN_FM_TUNER 6
#define AUDIO_DEVICE_TYPE_IN_TV_TUNER 13

__attribute__((visibility("hidden"), used))
void *gsiboot_audio_port_fixup(const void *port) {
    static void *real;
    static uintptr_t desc_vtable;
    if (!real) real = dlsym(RTLD_NEXT, "_ZN7android35aidl2legacy_AudioPort_audio_port_v7ERKNS_5media5audio6common9AudioPortEb");
    if (!desc_vtable) {
        void *vt = dlsym(RTLD_DEFAULT, "_ZTVN7android5media5audio6common22AudioDeviceDescriptionE");
        if (vt) desc_vtable = (uintptr_t)vt + 16;  // an object's vptr points past offset-to-top and RTTI
    }
    if (port && desc_vtable && FIX_ON(FIX_AUDIO)) {
        // The device description sits inside the port's ext union: find it by its vptr.
        for (size_t off = 0; off + 16 <= 1024; off += 8) {
            const uintptr_t *slot = (const uintptr_t *)((const char *)port + off);
            if (*slot != desc_vtable) continue;
            int32_t *type = (int32_t *)((char *)slot + 8);
            if (*type == AUDIO_DEVICE_TYPE_IN_FM_TUNER) {
                *type = AUDIO_DEVICE_TYPE_IN_TV_TUNER;
                static int logged;
                if (!logged++)
                    __android_log_print(ANDROID_LOG_INFO, "gsiboot", "audio HAL port: FM tuner input relabelled as TV tuner for Android 15");
            }
            break;
        }
    }
    return real;
}

__attribute__((naked, visibility("default")))
void _ZN7android35aidl2legacy_AudioPort_audio_port_v7ERKNS_5media5audio6common9AudioPortEb(void) {
    __asm__ volatile(
        "stp x29, x30, [sp, #-48]!\n"
        "mov x29, sp\n"
        "stp x0, x1, [sp, #16]\n"
        "str x8, [sp, #32]\n"
        "bl gsiboot_audio_port_fixup\n"
        "mov x16, x0\n"
        "ldp x0, x1, [sp, #16]\n"
        "ldr x8, [sp, #32]\n"
        "ldp x29, x30, [sp], #48\n"
        "br x16\n");
}

// 14. Camera metadata. The S26 camera HAL reports static metadata with tags added after
//     Android 15 (the first is tag 0x7 in section 0, android.colorCorrection.*). Android 15's
//     libcamera_metadata does not know their types, so validate_camera_metadata_structure()
//     fails ("Entry index 1 (0x7) had tag type -1") and cameraserver refuses the whole
//     characteristics block as "Malformed camera metadata received from HAL": every camera is
//     unavailable and apps report "open camera id:0 error". The type of each entry is stored
//     in the entry itself, so an unknown tag is harmless; only the lookup of its expected
//     type fails. When the real validator rejects a block, check just the memory-safety
//     bounds ourselves (header, entry table, data offsets, entry types) and accept it if
//     those hold. A block that is really corrupt still fails.
//     camera_metadata layout: uint32 size, version, flags, entry_count, entry_capacity,
//     entries_start, data_count, data_capacity, data_start, padding; uint64 vendor_id (48
//     bytes). An entry is 16 bytes: uint32 tag, count, data (offset, or up to 4 inline
//     bytes), uint8 type, 3 reserved. Type sizes: byte 1, int32 4, float 4, int64 8,
//     double 8, rational 8.
static int camera_metadata_bounds_ok(const void *meta, const size_t *expected) {
    static const uint8_t type_size[6] = {1, 4, 4, 8, 8, 8};
    const uint8_t *m = meta;
    const uint32_t *h = meta;
    uint32_t size = h[0], entry_count = h[3], entry_capacity = h[4], entries_start = h[5];
    uint32_t data_count = h[6], data_capacity = h[7], data_start = h[8];
    if (size < 48 || size > (64u << 20)) return 0;
    if (expected && *expected != size) return 0;
    if (entry_count > entry_capacity || data_count > data_capacity) return 0;
    uint64_t entries_end = (uint64_t)entries_start + (uint64_t)entry_capacity * 16;
    uint64_t data_end = (uint64_t)data_start + data_capacity;
    if (entries_start < 48 || entries_end > size || data_start < entries_end || data_end > size) return 0;
    for (uint32_t i = 0; i < entry_count; i++) {
        const uint8_t *e = m + entries_start + (size_t)i * 16;
        uint32_t count = *(const uint32_t *)(e + 4);
        uint8_t type = e[12];
        if (type > 5) return 0;
        uint64_t bytes = (uint64_t)count * type_size[type];
        if (bytes > 4) {
            uint32_t offset = *(const uint32_t *)(e + 8);
            if ((uint64_t)offset + bytes > data_count) return 0;
        }
    }
    return 1;
}

__attribute__((visibility("default")))
int validate_camera_metadata_structure(const void *meta, const size_t *expected_size) {
    static int (*real)(const void *, const size_t *);
    if (!real) real = (int (*)(const void *, const size_t *))dlsym(RTLD_NEXT, "validate_camera_metadata_structure");
    int ret = real ? real(meta, expected_size) : -22;
    if (ret == 0 || !meta || !FIX_ON(FIX_CAMERA)) return ret;
    if (!camera_metadata_bounds_ok(meta, expected_size)) return ret;
    static int logged;
    if (logged++ < 3)
        __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                            "camera metadata with tags unknown to Android 15 accepted (validator said %d)", ret);
    return 0;
}

// 15. Screen off in SurfaceFlinger. After setPowerMode(OFF) the guest's SurfaceFlinger calls
//     libcomposer_ext, which asks for the MediaTek vendor.mediatek.hardware.composer_ext
//     service up to 23 times, sleeping 100 ms between tries (a loop of 2.3 s on the SF main
//     thread). This phone is a Qualcomm one, the service does not exist, and going to sleep
//     (so a following power press, the lock screen, doze) waited for the loop. A 100 ms sleep on
//     the main thread that follows another one within 250 ms is skipped; nothing else in
//     SurfaceFlinger sleeps like that.
#include <time.h>
#include <unistd.h>
#include <sys/syscall.h>

static int in_surfaceflinger(void) {
    static int cached = -1;
    if (cached < 0) {
        char comm[32] = "";
        FILE *f = fopen("/proc/self/comm", "r");
        if (f) { if (!fgets(comm, sizeof comm, f)) comm[0] = 0; fclose(f); }
        cached = !strncmp(comm, "surfaceflinger", 14);
    }
    return cached;
}

static int skip_repeated_100ms(int64_t ns) {
    static int64_t last_end_ms;
    if (ns != 100000000LL) return 0;
    if (!FIX_ON(FIX_FASTOFF) || !in_surfaceflinger()) return 0;
    if ((pid_t)syscall(SYS_gettid) != getpid()) return 0;
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    int64_t now = (int64_t)t.tv_sec * 1000 + t.tv_nsec / 1000000;
    int skip = last_end_ms && now - last_end_ms < 250;
    last_end_ms = now + (skip ? 0 : 100);
    if (skip) {
        static int logged;
        if (logged++ < 2)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot", "surfaceflinger: repeated 100 ms wait skipped (composer_ext retry loop)");
    }
    return skip;
}

int nanosleep(const struct timespec *req, struct timespec *rem) {
    static int (*real)(const struct timespec *, struct timespec *);
    if (!real) real = (int (*)(const struct timespec *, struct timespec *))dlsym(RTLD_NEXT, "nanosleep");
    if (req && req->tv_sec == 0 && skip_repeated_100ms(req->tv_nsec)) return 0;
    return real(req, rem);
}

int usleep(useconds_t us) {
    static int (*real)(useconds_t);
    if (!real) real = (int (*)(useconds_t))dlsym(RTLD_NEXT, "usleep");
    if (us == 100000 && skip_repeated_100ms(100000000LL)) return 0;
    return real(us);
}

int clock_nanosleep(clockid_t clk, int flags, const struct timespec *req, struct timespec *rem) {
    static int (*real)(clockid_t, int, const struct timespec *, struct timespec *);
    if (!real) real = (int (*)(clockid_t, int, const struct timespec *, struct timespec *))dlsym(RTLD_NEXT, "clock_nanosleep");
    if (!(flags & TIMER_ABSTIME) && req && req->tv_sec == 0 && skip_repeated_100ms(req->tv_nsec)) return 0;
    return real(clk, flags, req, rem);
}

// 13b. vold busy loop. The One UI 9 guest's vold (MediaTek / Samsung build) spins on an empty
//     message queue: "handleMessage :: partition_id[0] ino[0] err[0]" / "result : ... ret[65441]"
//     thousands of times a second, one core at 100 % and logd at 90 % on top, which starves the
//     phone and evicts every other log line. The loop's only visible effect is that log write,
//     so pace it there: a 5 ms pause after each such line (about 200 iterations a second, nothing
//     else in vold is touched).
#include <sys/uio.h>

static int in_vold(void) {
    static int cached = -1;
    if (cached < 0) {
        char exe[64] = "";
        ssize_t n = readlink("/proc/self/exe", exe, sizeof exe - 1);
        if (n > 0) exe[n] = 0;
        size_t l = strlen(exe);
        cached = l >= 5 && !strcmp(exe + l - 5, "/vold");
    }
    return cached;
}

static void vold_pace(const struct iovec *iov, int n) {
    for (int i = 0; i < n; i++) {
        if (iov[i].iov_len >= 13 && memmem(iov[i].iov_base, iov[i].iov_len, "handleMessage", 13)) {
            struct timespec t = { 0, 5000000 };
            nanosleep(&t, NULL);
            return;
        }
    }
}

ssize_t writev(int fd, const struct iovec *iov, int n) {
    static ssize_t (*real)(int, const struct iovec *, int);
    if (!real) real = (ssize_t (*)(int, const struct iovec *, int))dlsym(RTLD_NEXT, "writev");
    if (in_vold()) vold_pace(iov, n);
    return real(fd, iov, n);
}

// 14. seccomp. The guest is newer than the kernel it runs on: Android 17's bionic installs
//     filters carrying an action this 6.1 MTK kernel does not implement, and the first
//     syscall checked against one hits "kernel BUG at kernel/seccomp.c:1386" in
//     __secure_computing. A BUG() in the kernel is a panic: the phone hard-reboots and the
//     user loses the temporary root - seen after a session, from a guest process that was
//     still alive. Guest processes gain nothing from their own filters here (the kernel
//     still enforces every check it implements), so report success and install nothing.
//     Always on: a panic is a safety matter, like the shutdown guard above.
#include <stdarg.h>
#include <sys/prctl.h>

#ifndef PR_SET_SECCOMP
#define PR_SET_SECCOMP 22
#endif
#ifndef SECCOMP_SET_MODE_FILTER
#define SECCOMP_SET_MODE_FILTER 1
#endif

__attribute__((visibility("default")))
int prctl(int option, ...) {
    va_list ap;
    unsigned long a2, a3, a4, a5;
    static int (*real)(int, unsigned long, unsigned long, unsigned long, unsigned long);
    if (!real) real = (int (*)(int, unsigned long, unsigned long, unsigned long, unsigned long))
        dlsym(RTLD_NEXT, "prctl");
    va_start(ap, option);
    a2 = va_arg(ap, unsigned long);
    a3 = va_arg(ap, unsigned long);
    a4 = va_arg(ap, unsigned long);
    a5 = va_arg(ap, unsigned long);
    va_end(ap);
    if (option == PR_SET_SECCOMP) {
        static int logged;
        if (logged++ < 2)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                                "seccomp filter not installed (a guest filter set BUGs this kernel)");
        return 0;
    }
    return real ? real(option, a2, a3, a4, a5) : -1;
}

__attribute__((visibility("default")))
int seccomp(unsigned int op, unsigned int flags, void *args) {
    static int (*real)(unsigned int, unsigned int, void *);
    if (!real) real = (int (*)(unsigned int, unsigned int, void *))dlsym(RTLD_NEXT, "seccomp");
    if (op == SECCOMP_SET_MODE_FILTER) {
        static int logged;
        if (logged++ < 2)
            __android_log_print(ANDROID_LOG_INFO, "gsiboot",
                                "seccomp() filter not installed (a guest filter set BUGs this kernel)");
        return 0;
    }
    return real ? real(op, flags, args) : -1;
}
