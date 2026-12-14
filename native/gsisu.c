/*
 * gsiboot-su: tiny `su` client for the guest session.
 *
 * Inside a guest there is no init and no Magisk unless the guest_magisk overlay is used.
 * GsiBoot's own rootd already runs there, so this client speaks the same socket protocol
 * and runs the command as root. It is installed as /system/xbin/su in the guest (the
 * guest's xbin is a tmpfs), which is where root apps look for su.
 *
 * Usage:
 *   su [-c] <command>       run a shell command
 *   su 0 <command>          accepted for compatibility
 *   su --socket <path> ...  override the daemon socket
 */
#define _GNU_SOURCE
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

#define DEFAULT_SOCKET "/data/local/tmp/gsiboot-rootd.sock"
#define MAX_CMD (1024u * 1024u)

struct request_header {
    uint32_t cmd_len;
    uint32_t reserved;
    uint64_t in_len;
} __attribute__((packed));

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

static size_t join(char *out, size_t cap, int argc, char **argv, int start) {
    size_t used = 0;
    for (int i = start; i < argc; i++) {
        const char *a = argv[i];
        size_t need = strlen(a) + 4;
        if (used + need >= cap) break;
        if (used > 0) out[used++] = ' ';
        out[used++] = '\'';
        for (const char *p = a; *p; p++) {
            if (*p == '\'') {
                memcpy(out + used, "'\\''", 4);
                used += 4;
            } else {
                out[used++] = *p;
            }
        }
        out[used++] = '\'';
    }
    out[used] = '\0';
    return used;
}

int main(int argc, char **argv) {
    const char *socket_path = getenv("GSIBOOT_ROOTD_SOCK");
    if (!socket_path || !*socket_path) socket_path = DEFAULT_SOCKET;

    int i = 1;
    while (i < argc) {
        if (strcmp(argv[i], "--socket") == 0 && i + 1 < argc) {
            socket_path = argv[++i];
            i++;
        } else if (strcmp(argv[i], "-c") == 0 && i + 1 < argc) {
            i++;
            break;
        } else if (strcmp(argv[i], "--") == 0) {
            i++;
            break;
        } else if (strcmp(argv[i], "-h") == 0 || strcmp(argv[i], "--help") == 0) {
            fprintf(stderr, "usage: su [--socket path] [-c] <command>\n");
            return 0;
        } else if (strcmp(argv[i], "root") == 0 || strcmp(argv[i], "0") == 0
                || strcmp(argv[i], "system") == 0 || strcmp(argv[i], "shell") == 0) {
            i++;
            break;
        } else if (argv[i][0] == '-' && argv[i][1] != '\0') {
            /* Unknown su flags (e.g. -s, -p): ignore them until the command. */
            i++;
        } else {
            break;
        }
    }

    char *command = NULL;
    if (i < argc) {
        command = malloc(MAX_CMD);
        if (!command) return 1;
        join(command, MAX_CMD, argc, argv, i);
    } else {
        command = strdup("/system/bin/sh");
        if (!command) return 1;
    }

    int fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) {
        perror("su: socket");
        free(command);
        return 1;
    }
    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    if (strlen(socket_path) >= sizeof(addr.sun_path)) {
        fprintf(stderr, "su: socket path too long\n");
        free(command);
        close(fd);
        return 1;
    }
    memcpy(addr.sun_path, socket_path, strlen(socket_path) + 1);
    if (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) != 0) {
        perror("su: connect");
        fprintf(stderr, "su: is the guest root daemon running? (%s)\n", socket_path);
        free(command);
        close(fd);
        return 1;
    }

    struct request_header header;
    header.cmd_len = (uint32_t)strlen(command);
    header.reserved = 0;
    header.in_len = UINT64_MAX;
    if (write_full(fd, &header, sizeof(header)) != 0
            || write_full(fd, command, header.cmd_len) != 0) {
        perror("su: write");
        free(command);
        close(fd);
        return 1;
    }
    shutdown(fd, SHUT_WR);
    free(command);

    char buffer[65536];
    for (;;) {
        ssize_t n = read(fd, buffer, sizeof(buffer));
        if (n > 0) {
            if (write_full(STDOUT_FILENO, buffer, (size_t)n) != 0) break;
            continue;
        }
        if (n < 0 && errno == EINTR) continue;
        break;
    }
    close(fd);
    return 0;
}
