// Starts the guest's zygote the way init would: creates the two zygote sockets
// as fd 3 and fd 4, builds the environment, and execs app_process64.
// The classpath variables are NOT hardcoded: the guest derives them from its own
// APEXes (see gsi_inner.sh) into /data/zygote_env as NAME=value lines, so this
// works for any GSI the user uploads.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>
#include <sys/prctl.h>
#include <sys/wait.h>

#define ENV_FILE "/data/zygote_env"
#define MAX_ENV 128

static void set_sockcreate(const char *ctx) {
    int f = open("/proc/self/attr/sockcreate", O_WRONLY);
    if (f < 0) return;
    if (ctx) (void)!write(f, ctx, strlen(ctx));
    else (void)!write(f, "", 0);
    close(f);
}

static int make_socket(const char *path) {
    unlink(path);
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (s < 0) return -1;
    struct sockaddr_un a;
    memset(&a, 0, sizeof a);
    a.sun_family = AF_UNIX;
    strncpy(a.sun_path, path, sizeof a.sun_path - 1);
    if (bind(s, (struct sockaddr *)&a, sizeof a) < 0) { close(s); return -1; }
    chmod(path, 0660);
    chown(path, 0, 1000);  // root:system, as in init.zygote64.rc
    if (listen(s, 8) < 0) { close(s); return -1; }
    return s;
}

int main(void) {
    // Own process group. The guest zygote was being SIGKILLed (status 137) before ART logged
    // a single line, i.e. by a kill aimed at our process group.
    // setpgid, NOT setsid: zygote's own ZygoteInit.main calls setpgid(0,0) and a *session*
    // leader cannot do that at all - it dies with "Failed to setpgid(0,0): EPERM" before
    // starting the runtime, silently, because its stderr went to /dev/null. A plain process
    // group leader satisfies that call and is equally out of reach of a group kill.
    setpgid(0, 0);
    // Do not inherit a parent-death signal: the switch shell may exit while the guest
    // must keep running.
    prctl(PR_SET_PDEATHSIG, 0);

    // Keep the launcher's own stderr on a high fd before 0/1/2 are replaced: zygote must get
    // /dev/null on 0..2 (its fork path walks /proc/self/fd and aborts on anything else), but
    // this process still has to report how zygote ended. Its silence is exactly what made
    // the last few sessions undiagnosable - the guest zygote vanished without one log line.
    int keep = fcntl(STDERR_FILENO, F_DUPFD, 300);

    // 0/1/2 must be /dev/null, exactly as init gives a service: zygote's fork path walks
    // /proc/self/fd and aborts on anything it does not know. Both failures seen here were
    // inherited descriptors: a log FILE on fd 2 ("Not allowlisted (89): .../takeover.log" -
    // the shell's own redirect, which survived because 0/1/2 already existed so the
    // open-until-fd-3 loop below never replaced them) and a FIFO. dup2 onto 0..2 explicitly,
    // then close everything above the four init would pass.
    int nul = open("/dev/null", O_RDWR);
    if (nul >= 0) {
        for (int i = 0; i < 3; i++) dup2(nul, i);
        if (nul > 2) close(nul);
    }

    set_sockcreate("u:object_r:zygote_socket:s0");
    int s1 = make_socket("/dev/socket/zygote");
    int s2 = make_socket("/dev/socket/usap_pool_primary");
    set_sockcreate(NULL);
    if (s1 < 0 || s2 < 0) { perror("zygote_exec: socket"); return 1; }

    // Park both above fd 4, then place them exactly on 3 and 4.
    int h1 = fcntl(s1, F_DUPFD, 10), h2 = fcntl(s2, F_DUPFD, 10);
    close(s1); close(s2);
    dup2(h1, 3); dup2(h2, 4);
    close(h1); close(h2);
    fcntl(3, F_SETFD, 0);
    fcntl(4, F_SETFD, 0);

    static char *envp[MAX_ENV];
    int n = 0;
    envp[n++] = "PATH=/system/bin:/system/xbin";
    envp[n++] = "ANDROID_ROOT=/system";
    envp[n++] = "ANDROID_DATA=/data";
    envp[n++] = "ANDROID_STORAGE=/storage";
    envp[n++] = "ANDROID_ART_ROOT=/apex/com.android.art";
    envp[n++] = "ANDROID_I18N_ROOT=/apex/com.android.i18n";
    envp[n++] = "ANDROID_TZDATA_ROOT=/apex/com.android.tzdata";
    envp[n++] = "EXTERNAL_STORAGE=/sdcard";
    envp[n++] = "ANDROID_SOCKET_zygote=3";
    envp[n++] = "ANDROID_SOCKET_usap_pool_primary=4";

    FILE *f = fopen(ENV_FILE, "r");
    if (!f) fprintf(stderr, "zygote_exec: %s missing, classpath will be empty\n", ENV_FILE);
    else {
        char line[16384];
        while (n < MAX_ENV - 1 && fgets(line, sizeof line, f)) {
            size_t l = strlen(line);
            while (l && (line[l - 1] == '\n' || line[l - 1] == '\r')) line[--l] = 0;
            if (l && strchr(line, '=')) envp[n++] = strdup(line);
        }
        fclose(f);
    }
    envp[n] = NULL;

    // Close every descriptor above the four init would hand to a service. A FIFO inherited
    // from the launching shell is enough to make zygote abort while forking system_server.
    for (int f = 5; f < 256; f++) close(f);

    // Best effort: let the process become the zygote domain. Ignored if refused.
    int af = open("/proc/self/attr/exec", O_WRONLY);
    if (af >= 0) { (void)!write(af, "u:r:zygote:s0", 13); close(af); }

    char *argv[] = {"zygote64", "-Xzygote", "/system/bin", "--zygote",
                    "--start-system-server", "--socket-name=zygote", NULL};
    // Fork instead of exec so the exit can be reported. In the child this is an ordinary
    // zygote (same fds, same env, same pid-in-its-own-process); in the parent it costs one
    // sleeping process that outlives the session only until the guard returns the phone.
    pid_t child = fork();
    if (child < 0) {
        perror("zygote_exec: fork");
        execve("/system/bin/app_process64", argv, envp);
        perror("zygote_exec: execve app_process64");
        return 1;
    }
    if (child == 0) {
        if (keep >= 0) close(keep);
        // init gives a zygote service oom_score_adj -1000 (init.zygote64.rc); started by
        // hand it inherited 0, so it was an ordinary LMK victim - and it was being killed
        // with SIGKILL about two minutes into every session ("[zygote_exec] zygote killed by
        // signal 9"), after which system_server spun on Connection refused until the phone
        // reset. Same protection init would have applied.
        int oom = open("/proc/self/oom_score_adj", O_WRONLY);
        if (oom >= 0) { (void)!write(oom, "-1000", 5); close(oom); }
        execve("/system/bin/app_process64", argv, envp);
        _exit(127);
    }
    int st = 0;
    if (waitpid(child, &st, 0) < 0) perror("zygote_exec: waitpid");
    if (keep >= 0) {
        if (WIFSIGNALED(st))
            dprintf(keep, "[zygote_exec] zygote killed by signal %d (%s)\n",
                    WTERMSIG(st), strsignal(WTERMSIG(st)));
        else if (WIFEXITED(st))
            dprintf(keep, "[zygote_exec] zygote exited with status %d\n", WEXITSTATUS(st));
        close(keep);
    }
    return 0;
}
