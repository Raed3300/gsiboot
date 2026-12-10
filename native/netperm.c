// netperm: read/modify the kernel's per-uid network permission store (netd_shared chunk map).
// The inet_create program looks up chunk uid/1152; a chunk is 128 u64 words, each word holds
// 9 uids x 7 permission bits. Bit 0x04 set = socket() fails with EPERM (verified against every
// app uid of the guest: denied exactly when the bit is set). The values come from the host, whose
// uids mean different apps than the guest's.
//   netperm get <uid>...        print the 7-bit field of each uid
//   netperm grant <uid>...      clear the no-network bit (0x04) for each uid
//   netperm grantfile <file>    same, uids read from a packages.list style file (2nd column)
//   netperm save <file>         write every chunk to a file
//   netperm restore <file>      write the saved chunks back
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <linux/bpf.h>

#define MAP "/sys/fs/bpf/netd_shared/map_netd_uid_permission_chunk_map"
#define CHUNK 1024
static int fd;
static int sys_bpf(int cmd, union bpf_attr *a) { return syscall(__NR_bpf, cmd, a, sizeof(*a)); }

static int lookup(uint32_t key, uint8_t *val) {
    union bpf_attr a; memset(&a, 0, sizeof(a));
    a.map_fd = fd; a.key = (uint64_t)(uintptr_t)&key; a.value = (uint64_t)(uintptr_t)val;
    return sys_bpf(BPF_MAP_LOOKUP_ELEM, &a);
}
static int update(uint32_t key, uint8_t *val) {
    union bpf_attr a; memset(&a, 0, sizeof(a));
    a.map_fd = fd; a.key = (uint64_t)(uintptr_t)&key; a.value = (uint64_t)(uintptr_t)val; a.flags = BPF_ANY;
    return sys_bpf(BPF_MAP_UPDATE_ELEM, &a);
}
static unsigned field(const uint8_t *chunk, uint32_t uid) {
    uint32_t word = (uid / 9) % 128, shift = (uid % 9) * 7;
    uint64_t w; memcpy(&w, chunk + word * 8, 8);
    return (w >> shift) & 0x7f;
}
static void setfield(uint8_t *chunk, uint32_t uid, unsigned v) {
    uint32_t word = (uid / 9) % 128, shift = (uid % 9) * 7;
    uint64_t w; memcpy(&w, chunk + word * 8, 8);
    w = (w & ~((uint64_t)0x7f << shift)) | ((uint64_t)v << shift);
    memcpy(chunk + word * 8, &w, 8);
}
static int grant(uint32_t uid) {
    uint8_t c[CHUNK];
    uint32_t key = uid / 1152;
    if (lookup(key, c) < 0) memset(c, 0, sizeof(c));
    if (!(field(c, uid) & 4)) return 0;
    setfield(c, uid, field(c, uid) & ~4u);
    return update(key, c);
}
int main(int argc, char **argv) {
    union bpf_attr a; memset(&a, 0, sizeof(a));
    a.pathname = (uint64_t)(uintptr_t)MAP;
    fd = sys_bpf(BPF_OBJ_GET, &a);
    if (fd < 0) { perror("obj_get"); return 1; }
    if (argc < 3) return 2;
    if (!strcmp(argv[1], "get")) {
        for (int i = 2; i < argc; i++) {
            uint32_t uid = atoi(argv[i]); uint8_t c[CHUNK];
            if (lookup(uid / 1152, c) < 0) printf("%u: no chunk\n", uid);
            else printf("%u: %02x\n", uid, field(c, uid));
        }
    } else if (!strcmp(argv[1], "grant")) {
        for (int i = 2; i < argc; i++) if (grant(atoi(argv[i])) < 0) perror("grant");
    } else if (!strcmp(argv[1], "grantfile")) {
        FILE *f = fopen(argv[2], "r"); char line[512];
        if (!f) { perror("open"); return 1; }
        while (fgets(line, sizeof(line), f)) {
            char *sp = strchr(line, ' '); if (!sp) continue;
            long uid = strtol(sp + 1, NULL, 10);
            if (uid >= 10000 && uid < 100000) grant(uid);
        }
        fclose(f);
    } else if (!strcmp(argv[1], "save")) {
        FILE *f = fopen(argv[2], "w"); uint32_t key = 0, next; int have = 0; uint8_t c[CHUNK];
        if (!f) { perror("open"); return 1; }
        for (;;) {
            memset(&a, 0, sizeof(a)); a.map_fd = fd;
            a.key = have ? (uint64_t)(uintptr_t)&key : 0; a.next_key = (uint64_t)(uintptr_t)&next;
            if (sys_bpf(BPF_MAP_GET_NEXT_KEY, &a) < 0) break;
            key = next; have = 1;
            if (lookup(key, c) < 0) continue;
            fwrite(&key, 4, 1, f); fwrite(c, CHUNK, 1, f);
        }
        fclose(f);
    } else if (!strcmp(argv[1], "restore")) {
        FILE *f = fopen(argv[2], "r"); uint32_t key; uint8_t c[CHUNK];
        if (!f) { perror("open"); return 1; }
        while (fread(&key, 4, 1, f) == 1 && fread(c, CHUNK, 1, f) == 1) if (update(key, c) < 0) perror("restore");
        fclose(f);
    }
    return 0;
}
