/*
 * gsigesture: watch input devices for Power + Volume Down held together for 5 seconds.
 *
 * The session guard gsi_guard.sh runs this as root while the guest is on screen and
 * returns the phone to the host when the request file appears. Events are read directly
 * from /dev/input/event* (no getevent shell loop, no extra process per event).
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#ifndef KEY_POWER
#define KEY_POWER 116
#endif
#ifndef KEY_VOLUMEDOWN
#define KEY_VOLUMEDOWN 114
#endif

#define MAX_DEV 32
#define HOLD_SECONDS 5

static double now_sec(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec / 1000000000.0;
}

int main(int argc, char **argv) {
    const char *out_path = argc > 1 && argv[1][0]
            ? argv[1] : "/data/local/tmp/gsiboot/return_request";
    pid_t parent = argc > 2 ? (pid_t)atoi(argv[2]) : 0;

    int fds[MAX_DEV];
    int nfds = 0;
    for (int i = 0; i < MAX_DEV; i++) fds[i] = -1;

    int power = 0, vol = 0;
    double hold_start = 0.0;

    for (;;) {
        if (nfds == 0) {
            for (int i = 0; i < MAX_DEV; i++) {
                char path[64];
                snprintf(path, sizeof(path), "/dev/input/event%d", i);
                int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
                if (fd < 0) continue;
                /* Only keep devices that can report a key event. */
                unsigned long bits[(KEY_MAX / (8 * sizeof(unsigned long))) + 1];
                memset(bits, 0, sizeof(bits));
                if (ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(bits)), bits) > 0) {
                    fds[nfds++] = fd;
                } else {
                    close(fd);
                }
                if (nfds >= MAX_DEV) break;
            }
            if (nfds == 0) {
                usleep(500000);
                if (parent > 0 && kill(parent, 0) != 0 && errno == ESRCH) return 0;
                continue;
            }
        }

        fd_set set;
        FD_ZERO(&set);
        int maxfd = -1;
        for (int i = 0; i < nfds; i++) {
            if (fds[i] < 0) continue;
            FD_SET(fds[i], &set);
            if (fds[i] > maxfd) maxfd = fds[i];
        }
        struct timeval tv = {0, 250000};
        int ready = select(maxfd + 1, &set, NULL, NULL, &tv);
        if (ready < 0 && errno != EINTR) {
            usleep(100000);
            continue;
        }
        if (ready > 0) {
            for (int i = 0; i < nfds; i++) {
                if (fds[i] < 0 || !FD_ISSET(fds[i], &set)) continue;
                struct input_event ev;
                while (read(fds[i], &ev, sizeof(ev)) == (ssize_t)sizeof(ev)) {
                    if (ev.type != EV_KEY) continue;
                    int state = ev.value != 0;
                    if (ev.code == KEY_POWER) power = state;
                    else if (ev.code == KEY_VOLUMEDOWN) vol = state;
                    else continue;
                    if (power && vol) {
                        if (hold_start <= 0.0) hold_start = now_sec();
                    } else {
                        hold_start = 0.0;
                    }
                }
            }
        }

        if (power && vol && hold_start > 0.0) {
            double held = now_sec() - hold_start;
            if (held >= HOLD_SECONDS) {
                mkdir("/data/local/tmp/gsiboot", 0777);
                FILE *fp = fopen(out_path, "w");
                if (fp) {
                    fprintf(fp, "gesture\nPower + Volume Down held for %d seconds\n",
                            HOLD_SECONDS);
                    fclose(fp);
                    chmod(out_path, 0644);
                }
                return 0;
            }
        }

        if (parent > 0 && kill(parent, 0) != 0 && errno == ESRCH) return 0;
    }
}
