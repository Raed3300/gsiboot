/*
 * gsiboot-rootd: root command daemon started by the LSPrivilege handoff.
 *
 * The exploit's rooted child execs this program with the app's private socket
 * path, the UID that launched the exploit, and a log path. Each connection is
 * authenticated with SO_PEERCRED and then served by /system/bin/sh with uid 0.
 *
 * Wire format (little-endian):
 *   uint32 cmd_len; uint32 reserved; uint64 in_len; char cmd[cmd_len]; input
 * in_len == UINT64_MAX means "read input until the client half-closes".
 * The child's stdout+stderr are streamed back verbatim; EOF marks completion.
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/types.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define MAX_CMD (1024u * 1024u)
#define COPY_BUF (64u * 1024u)
#define SOCK_SND_TIMEOUT_SEC 60

struct request_header {
    uint32_t cmd_len;
    uint32_t reserved;
    uint64_t in_len;
} __attribute__((packed));

struct input_job {
    int sock;
    int pipe_fd;
    uint64_t length;
};

struct output_job {
    int sock;
    int pipe_fd;
};

static int log_fd = -1;
/* Guest mode: extra callers are accepted when their uid is listed in this file, or when
 * they own the GsiBoot app data directory (the package manager assigns that uid at install
 * time, after the daemon has already started). */
static const char *allowlist_path;
static const char *app_data_path;
static const char *requests_path;
static const char *audit_path;
static const char *denials_path;

static void log_line(const char *fmt, ...);

static void append_path_line(const char *path, const char *fmt, ...) {
    if (!path || !*path) return;
    int fd = open(path, O_WRONLY | O_CREAT | O_APPEND, 0666);
    if (fd < 0) return;
    fchmod(fd, 0666);
    char buf[512];
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    if (n > 0) {
        size_t len = (size_t)n < sizeof(buf) ? (size_t)n : sizeof(buf) - 1;
        (void)write(fd, buf, len);
    }
    close(fd);
}

static void deny_line(const char *kind, uid_t uid, pid_t pid, const char *extra) {
    time_t now = time(NULL);
    append_path_line(denials_path, "%ld %s uid=%u pid=%d %s\n", (long)now, kind,
                     (unsigned)uid, (int)pid, extra ? extra : "");
    log_line("[!] %s uid=%u pid=%d %s\n", kind, (unsigned)uid, (int)pid, extra ? extra : "");
}

/* Allowlist line: <uid> [package] [expires-epoch]; expires 0/absent means forever. */
static int uid_listed(uid_t uid, pid_t pid) {
    if (!allowlist_path) return 0;
    FILE *fp = fopen(allowlist_path, "r");
    if (!fp) return 0;
    char line[256];
    int found = 0;
    while (fgets(line, sizeof(line), fp)) {
        char *end = NULL;
        unsigned long value = strtoul(line, &end, 10);
        if (end == line || (value != (unsigned long)uid)) continue;
        if (*end != '\0' && *end != ' ' && *end != '\t' && *end != '\r' && *end != '\n') continue;
        /* Fields after uid: [package] [expires-epoch]; an omitted or empty package
         * leaves the expiry as the next numeric token. */
        char *p = end;
        while (*p == ' ' || *p == '\t') p++;
        char tok1[128];
        size_t t1 = 0;
        while (*p && *p != ' ' && *p != '\t' && *p != '\r' && *p != '\n'
               && t1 + 1 < sizeof(tok1)) {
            tok1[t1++] = *p++;
        }
        tok1[t1] = '\0';
        while (*p == ' ' || *p == '\t') p++;
        long expires = 0;
        if (*p >= '0' && *p <= '9') {
            expires = strtol(p, NULL, 10);
        } else if (t1 > 0) {
            int numeric = 1;
            for (size_t i = 0; i < t1; i++) {
                if (tok1[i] < '0' || tok1[i] > '9') { numeric = 0; break; }
            }
            if (numeric) expires = strtol(tok1, NULL, 10);
        }
        if (expires > 0 && (time_t)expires <= time(NULL)) {
            char extra[64];
            snprintf(extra, sizeof(extra), "expired=%ld", expires);
            deny_line("expired-grant", uid, pid, extra);
            continue;
        }
        found = 1;
        break;
    }
    fclose(fp);
    return found;
}

static int caller_allowed(uid_t uid, uid_t allowed_uid, pid_t pid) {
    if (uid == 0 || uid == allowed_uid) return 1;
    if (app_data_path) {
        struct stat st;
        if (stat(app_data_path, &st) == 0 && st.st_uid == uid) return 1;
    }
    return uid_listed(uid, pid);
}

static void log_line(const char *fmt, ...) {
    if (log_fd < 0) return;
    char buf[512];
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    if (n <= 0) return;
    size_t len = (size_t)n < sizeof(buf) ? (size_t)n : sizeof(buf) - 1;
    (void)write(log_fd, buf, len);
}

static int read_full(int fd, void *buffer, size_t length) {
    unsigned char *p = (unsigned char *)buffer;
    while (length > 0) {
        ssize_t n = read(fd, p, length);
        if (n > 0) {
            p += n;
            length -= (size_t)n;
            continue;
        }
        if (n < 0 && errno == EINTR) continue;
        return -1;
    }
    return 0;
}

static int write_full(int fd, const void *buffer, size_t length) {
    const unsigned char *p = (const unsigned char *)buffer;
    while (length > 0) {
        ssize_t n = write(fd, p, length);
        if (n > 0) {
            p += n;
            length -= (size_t)n;
            continue;
        }
        if (n < 0 && errno == EINTR) continue;
        return -1;
    }
    return 0;
}

static void *pump_input(void *opaque) {
    struct input_job *job = (struct input_job *)opaque;
    unsigned char buffer[COPY_BUF];
    uint64_t left = job->length;
    while (left > 0) {
        size_t want = sizeof(buffer);
        if (left != UINT64_MAX && left < want) want = (size_t)left;
        ssize_t n = read(job->sock, buffer, want);
        if (n > 0) {
            if (write_full(job->pipe_fd, buffer, (size_t)n) != 0) break;
            if (left != UINT64_MAX) left -= (uint64_t)n;
            continue;
        }
        if (n < 0 && errno == EINTR) continue;
        break;
    }
    close(job->pipe_fd);
    free(job);
    return NULL;
}

static void *pump_output(void *opaque) {
    struct output_job *job = (struct output_job *)opaque;
    unsigned char buffer[COPY_BUF];
    for (;;) {
        ssize_t n = read(job->pipe_fd, buffer, sizeof(buffer));
        if (n > 0) {
            if (write_full(job->sock, buffer, (size_t)n) != 0) break;
            continue;
        }
        if (n < 0 && errno == EINTR) continue;
        break;
    }
    shutdown(job->sock, SHUT_WR);
    close(job->pipe_fd);
    free(job);
    return NULL;
}

/* Runs in a forked connection handler, so a per-command fork is safe. */
static void serve(int client, uid_t allowed_uid) {
    struct ucred cred;
    socklen_t cred_len = sizeof(cred);
    if (getsockopt(client, SOL_SOCKET, SO_PEERCRED, &cred, &cred_len) != 0) {
        log_line("[!] peer credential read failed errno=%d\n", errno);
        return;
    }
    if (!caller_allowed(cred.uid, allowed_uid, cred.pid)) {
        log_line("[!] rejected peer uid=%u pid=%d\n", (unsigned)cred.uid, (int)cred.pid);
        append_path_line(requests_path, "%ld %u %d\n", (long)time(NULL), (unsigned)cred.uid, (int)cred.pid);
        deny_line("rejected-peer", cred.uid, cred.pid, "not-on-allowlist");
        return;
    }
    append_path_line(audit_path, "%ld uid=%u pid=%d granted\n", (long)time(NULL),
                     (unsigned)cred.uid, (int)cred.pid);

    struct request_header header;
    if (read_full(client, &header, sizeof(header)) != 0) return;
    if (header.cmd_len == 0 || header.cmd_len > MAX_CMD) {
        log_line("[!] rejected command length=%u\n", (unsigned)header.cmd_len);
        return;
    }
    char *command = (char *)malloc((size_t)header.cmd_len + 1);
    if (!command) return;
    if (read_full(client, command, header.cmd_len) != 0) {
        free(command);
        return;
    }
    command[header.cmd_len] = '\0';
    {
        char safe[240];
        size_t j = 0;
        for (size_t i = 0; command[i] && j + 1 < sizeof(safe); i++) {
            char c = command[i];
            safe[j++] = (c == '\n' || c == '\r' || c == '|') ? ' ' : c;
        }
        safe[j] = '\0';
        append_path_line(audit_path, "%ld uid=%u pid=%d cmd=%s\n", (long)time(NULL),
                         (unsigned)cred.uid, (int)cred.pid, safe);
    }

    int input_pipe[2] = {-1, -1};
    int output_pipe[2] = {-1, -1};
    if (pipe(input_pipe) != 0 || pipe(output_pipe) != 0) {
        log_line("[!] pipe failed errno=%d\n", errno);
        free(command);
        if (input_pipe[0] >= 0) { close(input_pipe[0]); close(input_pipe[1]); }
        if (output_pipe[0] >= 0) { close(output_pipe[0]); close(output_pipe[1]); }
        return;
    }

    struct timeval send_timeout = {SOCK_SND_TIMEOUT_SEC, 0};
    setsockopt(client, SOL_SOCKET, SO_SNDTIMEO, &send_timeout, sizeof(send_timeout));

    pid_t child = fork();
    if (child == 0) {
        prctl(PR_SET_PDEATHSIG, SIGKILL);
        dup2(input_pipe[0], STDIN_FILENO);
        dup2(output_pipe[1], STDOUT_FILENO);
        dup2(output_pipe[1], STDERR_FILENO);
        close(input_pipe[0]);
        close(input_pipe[1]);
        close(output_pipe[0]);
        close(output_pipe[1]);
        close(client);
        execl("/system/bin/sh", "sh", "-c", command, (char *)NULL);
        _exit(127);
    }
    if (child < 0) {
        log_line("[!] shell fork failed errno=%d\n", errno);
        close(input_pipe[0]);
        close(input_pipe[1]);
        close(output_pipe[0]);
        close(output_pipe[1]);
        free(command);
        return;
    }

    free(command);
    close(input_pipe[0]);
    close(output_pipe[1]);

    pthread_t input_thread;
    pthread_t output_thread;
    struct input_job *ij = (struct input_job *)malloc(sizeof(*ij));
    struct output_job *oj = (struct output_job *)malloc(sizeof(*oj));
    int input_started = 0;
    int output_started = 0;
    if (ij) {
        ij->sock = client;
        ij->pipe_fd = input_pipe[1];
        ij->length = header.in_len;
        input_started = pthread_create(&input_thread, NULL, pump_input, ij) == 0;
        if (!input_started) free(ij);
    }
    if (!input_started) close(input_pipe[1]);
    if (oj) {
        oj->sock = client;
        oj->pipe_fd = output_pipe[0];
        output_started = pthread_create(&output_thread, NULL, pump_output, oj) == 0;
        if (!output_started) free(oj);
    }
    if (!output_started) close(output_pipe[0]);

    int status = 0;
    while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
    log_line("[*] command done uid=%u status=%d\n", (unsigned)cred.uid, status);

    if (output_started) pthread_join(output_thread, NULL);
    shutdown(client, SHUT_RDWR);
    if (input_started) pthread_join(input_thread, NULL);
    log_line("[*] connection closed uid=%u\n", (unsigned)cred.uid);
}

int main(int argc, char **argv) {
    if (argc < 4) {
        fprintf(stderr, "usage: %s <socket> <allowed-uid|any> <log> [allowlist] [app-data-dir]\n", argv[0]);
        return 2;
    }
    const char *socket_path = argv[1];
    const char *log_path = argv[3];
    char *end = NULL;
    uid_t allowed_uid = (uid_t)-1;
    if (strcmp(argv[2], "any") != 0) {
        unsigned long parsed_uid = strtoul(argv[2], &end, 10);
        if (!end || *end || end == argv[2]) {
            fprintf(stderr, "invalid uid: %s\n", argv[2]);
            return 2;
        }
        allowed_uid = (uid_t)parsed_uid;
    }
    allowlist_path = argc > 4 ? argv[4] : NULL;
    app_data_path = argc > 5 ? argv[5] : NULL;
    requests_path = argc > 6 ? argv[6] : NULL;
    audit_path = argc > 7 ? argv[7] : NULL;
    denials_path = argc > 8 ? argv[8] : NULL;

    if (strlen(socket_path) >= sizeof(((struct sockaddr_un *)0)->sun_path)) {
        fprintf(stderr, "socket path too long\n");
        return 2;
    }

    prctl(PR_SET_NAME, "gsiboot-rootd");
    umask(0);
    signal(SIGPIPE, SIG_IGN);
    signal(SIGCHLD, SIG_IGN);
    setenv("PATH", "/system/bin:/system/xbin:/sbin", 1);

    log_fd = open(log_path, O_WRONLY | O_CREAT | O_APPEND, 0644);
    if (log_fd >= 0) fchmod(log_fd, 0644);
    log_line("[*] rootd start pid=%d uid=%u socket=%s%s\n", (int)getpid(), (unsigned)allowed_uid, socket_path,
             allowlist_path ? " (allowlist)" : "");

    int listener = socket(AF_UNIX, SOCK_STREAM, 0);
    if (listener < 0) {
        log_line("[!] socket failed errno=%d\n", errno);
        return 1;
    }
    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    memcpy(addr.sun_path, socket_path, strlen(socket_path) + 1);
    unlink(socket_path);
    if (bind(listener, (struct sockaddr *)&addr, sizeof(addr)) != 0) {
        log_line("[!] bind failed errno=%d path=%s\n", errno, socket_path);
        close(listener);
        return 1;
    }
    chmod(socket_path, allowlist_path ? 0666 : 0600);
    if (allowed_uid != (uid_t)-1 && chown(socket_path, allowed_uid, (gid_t)-1) != 0) {
        log_line("[!] chown socket failed errno=%d\n", errno);
    }
    if (listen(listener, 8) != 0) {
        log_line("[!] listen failed errno=%d\n", errno);
        close(listener);
        return 1;
    }
    log_line("[*] listening socket=%s uid=%u\n", socket_path, (unsigned)allowed_uid);

    for (;;) {
        int client = accept(listener, NULL, NULL);
        if (client < 0) {
            if (errno == EINTR) continue;
            log_line("[!] accept failed errno=%d\n", errno);
            sleep(1);
            continue;
        }
        pid_t handler = fork();
        if (handler == 0) {
            close(listener);
            signal(SIGCHLD, SIG_DFL);
            serve(client, allowed_uid);
            close(client);
            _exit(0);
        }
        if (handler < 0) {
            log_line("[!] handler fork failed errno=%d\n", errno);
            close(client);
        } else {
            close(client);
        }
    }
}
