// Keeps the kernel's software watchdog fed while the host framework is down.
//
// Samsung's kernel (Galaxy A35, Exynos 1380) has a "softdog" on /dev/watchdog1 (group system; /dev/watchdog and watchdog0 are the
// SoC watchdog, fed by the kernel): if nothing pings it for 100 s it
// panics the phone ("Software Watchdog Timer expired 100s", reset cause KP). On the stock system the Java
// Watchdog thread of the host's system_server pings it every 30 s; once the takeover stops that framework nobody
// does, and every session died about 100 s later. The old feeder (a shell loop doing echo > /dev/watchdog)
// opened the node by path on every round, which stops working after the pivot_root into the guest (the guest's
// /dev has no such node) and cannot open it at all while the host's system_server still holds it. This one opens
// it once, retrying until it succeeds, and then keeps the descriptor for the rest of the session: an open file
// survives the root switch. It never writes the magic character 'V', so the watchdog is never disarmed.
// usage: wdfeed [device] [seconds]    (defaults: /dev/watchdog1, 2)
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include <unistd.h>

int main(int argc, char **argv) {
    const char *dev = argc > 1 ? argv[1] : "/dev/watchdog1";
    int period = argc > 2 ? atoi(argv[2]) : 2;
    if (period < 1) period = 2;
    int fd = -1;
    int tries = 0;
    while ((fd = open(dev, O_WRONLY | O_CLOEXEC)) < 0) {
        if (!tries++) fprintf(stderr, "wdfeed: cannot open %s yet (%d), retrying\n", dev, errno);
        usleep(200000);
    }
    fprintf(stderr, "wdfeed: %s open after %d tries, pinging every %d s\n", dev, tries, period);
    for (;;) {
        if (write(fd, "1", 1) < 0) {
            fprintf(stderr, "wdfeed: write failed (%d)\n", errno);
        }
        struct timespec ts = { period, 0 };
        nanosleep(&ts, NULL);
    }
}
