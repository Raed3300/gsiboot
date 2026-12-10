// Keeps the host's own binder services reachable across a guest session.
//
// Host and guest share one servicemanager. The guest starts its own vold, which
// registers "vold" over the host vold's entry; when the guest vold is killed at the end
// of the session the name disappears, the restarted host system_server cannot commit
// its boot checkpoint ("Checkpoint commit failed") and reboots the phone.
//
// Started before the guest, this takes a reference to each named host service and
// waits. On SIGUSR1 (from gsi_return.sh, after the guest's daemons are gone) it adds
// the same binders back under their names and exits.
//   svckeep vold android.system.vold.IVold/default
#include <android/binder_ibinder.h>
#include <dlfcn.h>
#include <signal.h>
#include <stdio.h>

#define MAX_SVC 8

int main(int argc, char **argv) {
    AIBinder *(*check)(const char *) =
        (AIBinder * (*)(const char *)) dlsym(RTLD_DEFAULT, "AServiceManager_checkService");
    binder_status_t (*add)(AIBinder *, const char *) =
        (binder_status_t(*)(AIBinder *, const char *))dlsym(RTLD_DEFAULT, "AServiceManager_addService");
    if (!check || !add) { fprintf(stderr, "svckeep: no AServiceManager_*\n"); return 1; }

    const char *names[MAX_SVC];
    AIBinder *held[MAX_SVC];
    int n = 0;
    for (int i = 1; i < argc && n < MAX_SVC; i++) {
        AIBinder *b = check(argv[i]);
        fprintf(stderr, "svckeep: %s %s\n", argv[i], b ? "held" : "not registered, skipped");
        if (b) { names[n] = argv[i]; held[n] = b; n++; }
    }
    if (!n) return 1;

    sigset_t set;
    sigemptyset(&set);
    sigaddset(&set, SIGUSR1);
    sigaddset(&set, SIGTERM);
    sigprocmask(SIG_BLOCK, &set, NULL);
    fprintf(stderr, "svckeep: ready\n");
    fflush(stderr);
    int sig = 0;
    sigwait(&set, &sig);
    if (sig != SIGUSR1) { fprintf(stderr, "svckeep: stopped without restoring\n"); return 0; }

    int failed = 0;
    for (int i = 0; i < n; i++) {
        binder_status_t rc = add(held[i], names[i]);
        fprintf(stderr, "svckeep: re-added %s (rc %d)\n", names[i], (int)rc);
        if (rc != STATUS_OK) failed = 1;
    }
    return failed;
}
