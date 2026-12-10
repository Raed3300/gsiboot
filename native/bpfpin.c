// bpfpin: create a BPF hash map and pin it in bpffs.
//   bpfpin <path> <key_size> <value_size> <max_entries> [ringbuf]
// Used when the guest's connectivity module opens a map the (older or newer) host never created,
// e.g. /sys/fs/bpf/netd_shared/map_netd_uid_permission_map. The guest only needs the open to work;
// the kernel's programs keep using the host's own maps. Does nothing when the path exists.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <errno.h>
#include <sys/syscall.h>
#include <linux/bpf.h>

static int sys_bpf(int cmd, union bpf_attr *a) { return syscall(__NR_bpf, cmd, a, sizeof(*a)); }

int main(int argc, char **argv) {
    if (argc < 5) { fprintf(stderr, "usage: bpfpin <path> <key> <value> <max>\n"); return 2; }
    union bpf_attr a;
    memset(&a, 0, sizeof(a));
    a.pathname = (uint64_t)(uintptr_t)argv[1];
    int ex = sys_bpf(BPF_OBJ_GET, &a);
    if (ex >= 0) { printf("exists\n"); return 0; }
    memset(&a, 0, sizeof(a));
    a.map_type = (argc > 5 && !strcmp(argv[5], "ringbuf")) ? 27 /* BPF_MAP_TYPE_RINGBUF */ : BPF_MAP_TYPE_HASH;
    a.key_size = atoi(argv[2]);
    a.value_size = atoi(argv[3]);
    a.max_entries = atoi(argv[4]);
    int fd = sys_bpf(BPF_MAP_CREATE, &a);
    if (fd < 0) { perror("map_create"); return 1; }
    memset(&a, 0, sizeof(a));
    a.pathname = (uint64_t)(uintptr_t)argv[1];
    a.bpf_fd = fd;
    if (sys_bpf(BPF_OBJ_PIN, &a) < 0) { perror("obj_pin"); return 1; }
    printf("pinned %s\n", argv[1]);
    return 0;
}
