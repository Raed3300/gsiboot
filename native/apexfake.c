// Stand-in for the guest's apexd, which cannot run here: the real daemon would try to
// activate every APEX again (loop devices, dm-verity, /apex mounts) and reboot the phone
// when that fails. The host's own apexd exits after boot and registers no "apexservice",
// yet the guest's system_server needs it (ApexManager asks for the active packages).
//
// Serves the read-only part of android.apex.IApexService (Android 15 transaction numbers
// and ApexInfo layout, taken from the guest's framework) from the APEX list that
// apexinfo generated for the guest in /apex/apex-info-list.xml.
#include <android/binder_ibinder.h>
#include <android/binder_parcel.h>
#include <android/binder_status.h>
#include <dlfcn.h>
#include <pthread.h>
#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_APEX 128

/* Re-registration: servicemanager keys the name, not the binder. When an older
   apexfake (a leftover from a previous session) dies after we registered, the
   late death notification removes OUR registration too ("Bad state? Late death
   notification?") and the guest's system_server finds nothing. Both a
   registration callback and a slow periodic re-add cover that. */
static AIBinder *g_svc;
static binder_status_t (*g_add_service)(AIBinder *, const char *);

static void on_registration(void *ctx, const char *name, const AIBinder *binder) {
    (void)ctx; (void)name;
    if (binder == NULL && g_add_service && g_svc) {
        binder_status_t rc = g_add_service(g_svc, "apexservice");
        fprintf(stderr, "apexfake: registration lost; re-added (rc %d)\n", (int)rc);
    }
}

static void *reregister_thread(void *arg) {
    (void)arg;
    for (;;) {
        sleep(10);
        if (g_add_service && g_svc) {
            binder_status_t rc = g_add_service(g_svc, "apexservice");
            if (rc != STATUS_OK)
                fprintf(stderr, "apexfake: periodic re-register failed (rc %d)\n", (int)rc);
        }
    }
    return NULL;
}

struct apex {
    char name[160], path[256], pre[256], version_name[64];
    long long version;
    int factory, active;
};

static struct apex apexes[MAX_APEX];
static int napex;

static int attr(const char *line, const char *key, char *out, size_t cap) {
    char pat[64];
    snprintf(pat, sizeof pat, " %s=\"", key);
    const char *p = strstr(line, pat);
    if (!p) return 0;
    p += strlen(pat);
    const char *e = strchr(p, '"');
    if (!e) return 0;
    size_t n = (size_t)(e - p);
    if (n >= cap) n = cap - 1;
    memcpy(out, p, n);
    out[n] = 0;
    return 1;
}

static void load_list(void) {
    FILE *f = fopen("/apex/apex-info-list.xml", "r");
    if (!f) { perror("apexfake: /apex/apex-info-list.xml"); return; }
    char line[1024], tmp[64];
    while (napex < MAX_APEX && fgets(line, sizeof line, f)) {
        if (!strstr(line, "<apex-info ")) continue;
        struct apex *a = &apexes[napex];
        memset(a, 0, sizeof *a);
        if (!attr(line, "moduleName", a->name, sizeof a->name)) continue;
        attr(line, "modulePath", a->path, sizeof a->path);
        attr(line, "preinstalledModulePath", a->pre, sizeof a->pre);
        attr(line, "versionName", a->version_name, sizeof a->version_name);
        if (attr(line, "versionCode", tmp, sizeof tmp)) a->version = atoll(tmp);
        a->factory = attr(line, "isFactory", tmp, sizeof tmp) && !strcmp(tmp, "true");
        a->active = attr(line, "isActive", tmp, sizeof tmp) && !strcmp(tmp, "true");
        // The image's own list has entries for APEXes stripped from the build
        // (com.google.android.gmssystem claims isActive=true but its module file
        // is gone). PackageManagerService parses every active entry's modulePath
        // at boot and aborts on the missing file, so hide such entries.
        if (a->path[0] && access(a->path, F_OK) != 0) {
            fprintf(stderr, "apexfake: hiding %s (no file at %s)\n", a->name, a->path);
            continue;
        }
        napex++;
    }
    fclose(f);
}

static void write_str(AParcel *out, const char *s) { AParcel_writeString(out, s, (int32_t)strlen(s)); }

// android.apex.ApexInfo as the Android 15 framework reads it: a size header, three
// strings, the version code, the version name and four booleans written as ints.
static void write_info(AParcel *out, const struct apex *a) {
    int32_t start = AParcel_getDataPosition(out);
    AParcel_writeInt32(out, 0);
    write_str(out, a->name);
    write_str(out, a->path);
    write_str(out, a->pre);
    AParcel_writeInt64(out, a->version);
    write_str(out, a->version_name);
    AParcel_writeInt32(out, a->factory);
    AParcel_writeInt32(out, a->active);
    AParcel_writeInt32(out, 0);  // hasClassPathJars
    AParcel_writeInt32(out, 0);  // activeApexChanged
    int32_t end = AParcel_getDataPosition(out);
    AParcel_setDataPosition(out, start);
    AParcel_writeInt32(out, end - start);
    AParcel_setDataPosition(out, end);
}

static void status_ok(AParcel *out) {
    AStatus *s = AStatus_newOk();
    AParcel_writeStatusHeader(out, s);
    AStatus_delete(s);
}

static bool name_alloc(void *data, int32_t len, char **buf) {
    if (len < 0) return false;
    char *s = malloc((size_t)len + 1);
    if (!s) return false;
    *(char **)data = s;
    *buf = s;
    return true;
}

static void list_reply(AParcel *out, int active_only) {
    status_ok(out);
    int n = 0;
    for (int i = 0; i < napex; i++) if (!active_only || apexes[i].active) n++;
    AParcel_writeInt32(out, n);
    for (int i = 0; i < napex; i++) {
        if (active_only && !apexes[i].active) continue;
        AParcel_writeInt32(out, 1);
        write_info(out, &apexes[i]);
    }
}

static void *on_create(void *args) { return args; }
static void on_destroy(void *userdata) { (void)userdata; }

static binder_status_t on_transact(AIBinder *binder, transaction_code_t code, const AParcel *in, AParcel *out) {
    (void)binder;
    switch (code) {
    case 0x5f4e5446:                                // INTERFACE_TRANSACTION ('_NTF'):
        status_ok(out);                              // classic reply, just the descriptor
        write_str(out, "android.apex.IApexService");
        return STATUS_OK;
    case 7: list_reply(out, 1); return STATUS_OK;   // getActivePackages
    case 8: list_reply(out, 0); return STATUS_OK;   // getAllPackages
    case 6:                                          // getStagedApexInfos
    case 4:                                          // getSessions
        status_ok(out);
        AParcel_writeInt32(out, 0);
        return STATUS_OK;
    case 17: {                                       // getActivePackage(String)
        char *name = NULL;
        AParcel_readString(in, &name, name_alloc);
        status_ok(out);
        const struct apex *hit = NULL;
        for (int i = 0; name && i < napex; i++)
            if (apexes[i].active && !strcmp(apexes[i].name, name)) { hit = &apexes[i]; break; }
        free(name);
        AParcel_writeInt32(out, hit ? 1 : 0);
        if (hit) write_info(out, hit);
        return STATUS_OK;
    }
    case 3: case 10: case 13: case 19: case 23:     // markStagedSessionSuccessful, revertActiveSessions,
        status_ok(out);                              // destroyDeSnapshots, resumeRevertIfNeeded,
        return STATUS_OK;                            // markBootCompleted
    default:
        // Unknown call (a newer image numbers the methods differently, e.g. markBootCompleted):
        // answer "OK, nothing" like the placeholders. An exception here killed system_server
        // at boot phase 1000 (StagingManager.markBootCompleted).
        status_ok(out);
        AParcel_writeInt32(out, 0);
        return STATUS_OK;
    }
}


/* Placeholder services listed in /data/fake_services.txt (one name per line). Images from another
   vendor wait forever, on their main thread, for HALs this phone does not have (for ColorOS:
   vendor.oplus.hardware.engineer.IEngineer/default); the watchdog then kills system_server.
   A binder that answers every call with "OK, nothing" lets that code carry on. */
static binder_status_t on_transact_generic(AIBinder *binder, transaction_code_t code, const AParcel *in, AParcel *out) {
    (void)binder; (void)in;
    if (code == 0x5f4e5446) { status_ok(out); write_str(out, "gsiboot.placeholder"); return STATUS_OK; }
    status_ok(out);
    AParcel_writeInt32(out, 0);
    return STATUS_OK;
}

/* vendor.oplus.hardware.stability.oplus_project.IOplusProject is different: ColorOS calls it
   from the framework and does not expect nulls. android.os.ProjectManager.getHungtask() does
   `service.get_hungtask().equals("no_task")`, so a String answer of "nothing" (what the generic
   handler sends) is a NullPointerException in a system_server dispatch thread - observed as
   "FATAL EXCEPTION IN SYSTEM PROCESS: O_IOdfd_2" about 15 s into every boot, which the dead-man
   switch turned into a revert. Answer by return type instead: transaction codes and types are
   from vendor.oplus.hardware.stability.oplus_project-V1-java.jar in the image. Strings get a
   non-empty value because an empty one reads back as null here; get_hungtask()'s "no_task" is
   what the real HAL reports when there is nothing to report. */
static int project_string_code(int code) {
    switch (code) {
    case 2:  /* get_force_reboot */
    case 4:  /* get_hungtask */
    case 5:  /* get_mt_gpio */
    case 6:  /* get_ocp */
    case 7:  /* get_opboot */
    case 9:  /* get_oplusocp_status */
    case 10: /* get_opluspoff_reason */
    case 11: /* get_opluspon_reason */
    case 13: /* get_phoenix */
    case 14: /* get_pmic_info */
    case 15: /* get_poff_reason */
    case 16: /* get_pon_reason */
    case 20: /* get_serial_ID */
    case 21: /* get_shutdown_detect */
    case 23: /* miscModule2Load */
    case 24: /* miscModuleBlocklist */
    case 25: /* miscReadLinkedModules */
    case 27: /* read_theia_node */
        return 1;
    default:
        return 0;
    }
}

static binder_status_t on_transact_project(AIBinder *binder, transaction_code_t code, const AParcel *in, AParcel *out) {
    (void)binder; (void)in;
    if (code == 0x5f4e5446) {
        status_ok(out);
        write_str(out, "vendor.oplus.hardware.stability.oplus_project.IOplusProject");
        return STATUS_OK;
    }
    status_ok(out);
    if (project_string_code((int)code)) write_str(out, (int)code == 4 ? "no_task" : "0");
    else AParcel_writeInt32(out, 0);   /* int, boolean and int[] returns: 0 / false / empty */
    return STATUS_OK;
}

/* Publish a service the host already runs under a second name. The host's HALs use their own
   instance names (the Xiaomi vibrator HAL is .../vibratorfeature) while the image's framework
   looks up the AOSP name (.../default) and then behaves as if the hardware were absent.
   servicemanager keys names, not binders, so the remote binder can be registered again under
   the name the image expects; clients then talk to the host's own implementation.
   /data/hal_alias.txt lines: <existing instance>=<name the guest looks up> */
static void register_placeholders(binder_status_t (*add)(AIBinder *, const char *)) {
    FILE *f = fopen("/data/fake_services.txt", "r");
    if (!f) return;
    void (*mark)(AIBinder *) = (void (*)(AIBinder *))dlsym(RTLD_DEFAULT, "AIBinder_markSystemStability");
    char line[256];
    while (fgets(line, sizeof line, f)) {
        line[strcspn(line, "\r\n")] = 0;
        if (!line[0] || line[0] == '#') continue;
        // The caller puts the interface descriptor in front of every call and the NDK refuses a
        // binder whose class has another one (the Java side then sees an IllegalArgumentException
        // that killed system_server). AIDL-style names carry it: <descriptor>/<instance>.
        char *desc = strdup(line);
        char *slash = strchr(desc, '/');
        if (slash) *slash = 0;
        AIBinder_Class *cls = AIBinder_Class_define(desc, on_create, on_destroy,
                strstr(desc, "oplus_project.IOplusProject") ? on_transact_project : on_transact_generic);
        AIBinder *b = AIBinder_new(cls, NULL);
        if (mark) mark(b);
        binder_status_t rc = add(b, line);
        fprintf(stderr, "apexfake: placeholder %s (%s) = %d\n", line, desc, (int)rc);
    }
    fclose(f);
}

int main(void) {
    load_list();
    fprintf(stderr, "apexfake: %d APEXes\n", napex);

    void (*start_pool)(void) = (void (*)(void))dlsym(RTLD_DEFAULT, "ABinderProcess_startThreadPool");
    void (*join_pool)(void) = (void (*)(void))dlsym(RTLD_DEFAULT, "ABinderProcess_joinThreadPool");
    if (!start_pool || !join_pool) { fprintf(stderr, "apexfake: no ABinderProcess_*\n"); return 1; }

    AIBinder_Class *cls = AIBinder_Class_define("android.apex.IApexService", on_create, on_destroy, on_transact);
    AIBinder *svc = AIBinder_new(cls, NULL);
    g_svc = svc;
    // system_server runs with SYSTEM binder stability and silently refuses
    // STABILITY_NONE objects on lookup (the client libbinder answers
    // PERMISSION_DENIED). Every plain-name system service (surfaceflinger,
    // vold, the real apexd) marks SYSTEM stability; exported since NDK 30 but
    // present in both the A15 and A17 libbinder_ndk, so dlsym it.
    void (*mark_system)(AIBinder *) =
        (void (*)(AIBinder *))dlsym(RTLD_DEFAULT, "AIBinder_markSystemStability");
    if (mark_system) { mark_system(svc); fprintf(stderr, "apexfake: marked SYSTEM stability\n"); }
    else fprintf(stderr, "apexfake: no AIBinder_markSystemStability; system_server will refuse the binder\n");
    // AServiceManager_* and ABinderProcess_* are platform APIs the NDK headers do not ship.
    binder_status_t (*add_service)(AIBinder *, const char *) =
        (binder_status_t (*)(AIBinder *, const char *))dlsym(RTLD_DEFAULT, "AServiceManager_addService");
    if (!add_service) { fprintf(stderr, "apexfake: no AServiceManager_addService\n"); return 1; }
    g_add_service = add_service;
    binder_status_t rc = add_service(svc, "apexservice");
    fprintf(stderr, "apexfake: addService(apexservice) = %d\n", (int)rc);
    if (rc != STATUS_OK) return 1;

    void (*reg_notes)(const char *, const char *, void (*)(void *, const char *, const AIBinder *)) =
        (void (*)(const char *, const char *, void (*)(void *, const char *, const AIBinder *)))
        dlsym(RTLD_DEFAULT, "AServiceManager_registerForNotifications");
    if (reg_notes) reg_notes("apexservice", NULL, on_registration);
    else fprintf(stderr, "apexfake: no registerForNotifications; periodic re-add only\n");
    register_placeholders(add_service);
    pthread_t th;
    pthread_create(&th, NULL, reregister_thread, NULL);

    start_pool();
    join_pool();
    return 0;
}
