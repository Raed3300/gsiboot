/*
 * gsiboot-resetprop: small resetprop-compatible property editor.
 *
 * The GSI boot fixes need to present the guest image's Android version on top of
 * the host's property area. `setprop` cannot change existing ro.* properties and
 * a temporary-root (LSPrivilege) session has no Magisk resetprop. This tool maps
 * the property area files read-write as root and edits prop_info entries in
 * place, which is the same mechanism resetprop uses.
 *
 * Supported interface (the subset the boot/return scripts use):
 *   resetprop -n NAME VALUE     set a property directly, or add it through
 *                               property_service when it does not exist yet
 *   resetprop NAME VALUE        same, without the -n flag
 *   resetprop -d NAME           remove a property (empty value)
 *   resetprop NAME              print a property value
 *   resetprop --file FILE       set every KEY=VALUE line in FILE
 *
 * Values are limited to PROP_VALUE_MAX-1 bytes. Longer ro.* values are replaced
 * through the property trie; longer mutable values are passed to property
 * service, which rejects them as it always has.
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/types.h>
#include <unistd.h>

#ifndef FUTEX_WAKE
#include <linux/futex.h>
#endif

#define AREA_HEADER 128u
#define TRIE_HEADER 20u
#define PROP_LONG_FLAG (1u << 16)
#define AREA_MAGIC 0x504f5250u

struct prop_area_hdr {
    uint32_t bytes_used;
    uint32_t serial;
    uint32_t magic;
    uint32_t version;
    uint32_t reserved[28];
};

struct prop_info_hdr {
    uint32_t serial;
    union {
        char value[PROP_VALUE_MAX];
        struct {
            char error_message[56];
            uint32_t offset;
        } long_property;
    };
    char name[0];
};

struct trie_node {
    uint32_t namelen;
    uint32_t prop;
    uint32_t left;
    uint32_t right;
    uint32_t children;
    char name[0];
};

struct mapping {
    const char* start;
    const char* end;
    unsigned long offset;
    char path[PATH_MAX];
};

static int verbose;

static void log_line(const char* fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vfprintf(stderr, fmt, ap);
    va_end(ap);
}

#define LOG(...) do { if (verbose) log_line(__VA_ARGS__); } while (0)

static void futex_wake(uint32_t* addr) {
    syscall(SYS_futex, addr, FUTEX_WAKE, INT32_MAX, NULL, NULL, 0);
}

/* /proc/self/maps line -> file offset + path for the mapping holding `addr`. */
static int mapping_for(const void* addr, struct mapping* out) {
    FILE* f = fopen("/proc/self/maps", "re");
    if (!f) return -1;
    char line[PATH_MAX + 256];
    int found = -1;
    while (fgets(line, sizeof(line), f)) {
        unsigned long start, end, offset, inode;
        char perms[8], dev[16];
        int consumed = 0;
        if (sscanf(line, "%lx-%lx %7s %lx %15s %lu %n",
                   &start, &end, perms, &offset, dev, &inode, &consumed) < 6) {
            continue;
        }
        if ((const char*)addr < (const char*)start || (const char*)addr >= (const char*)end) continue;
        char* path = line + consumed;
        while (*path == ' ') path++;
        char* nl = strchr(path, '\n');
        if (nl) *nl = 0;
        char* deleted = strstr(path, " (deleted)");
        if (deleted) *deleted = 0;
        if (path[0] != '/') continue;
        out->start = (const char*)start;
        out->end = (const char*)end;
        out->offset = offset;
        snprintf(out->path, sizeof(out->path), "%s", path);
        found = 0;
        break;
    }
    fclose(f);
    return found;
}

static uint32_t data_size_of(const struct prop_area_hdr* area, size_t file_size) {
    (void)area;
    return file_size > AREA_HEADER ? (uint32_t)(file_size - AREA_HEADER) : 0;
}

static struct trie_node* node_at(char* data, uint32_t size, uint32_t off) {
    if (off > size || size - off < TRIE_HEADER) return NULL;
    struct trie_node* n = (struct trie_node*)(data + off);
    uint32_t namelen = __atomic_load_n(&n->namelen, __ATOMIC_RELAXED);
    if (namelen > size - off - TRIE_HEADER) return NULL;
    return n;
}

static uint32_t load_off(const uint32_t* p) {
    return __atomic_load_n(p, __ATOMIC_RELAXED);
}

static uint32_t find_sibling(char* data, uint32_t size, uint32_t first,
                             const char* name, uint32_t namelen) {
    uint32_t cur = first;
    unsigned guard = 0;
    while (cur && guard++ < 1024) {
        struct trie_node* n = node_at(data, size, cur);
        if (!n) return 0;
        uint32_t nl = __atomic_load_n(&n->namelen, __ATOMIC_RELAXED);
        int cmp;
        if (namelen < nl) cmp = -1;
        else if (namelen > nl) cmp = 1;
        else cmp = strncmp(name, n->name, namelen);
        if (cmp == 0) return cur;
        cur = load_off(cmp < 0 ? &n->left : &n->right);
    }
    return 0;
}

/* Find the prop_trie_node for a property name. Offsets are relative to data_. */
static uint32_t find_trie_node(char* data, uint32_t size, const char* name) {
    const char* remaining = name;
    uint32_t current = 0;
    unsigned guard = 0;
    while (guard++ < 1024) {
        const char* sep = strchr(remaining, '.');
        int want_subtree = sep != NULL;
        size_t len = want_subtree ? (size_t)(sep - remaining) : strlen(remaining);
        if (len == 0) return 0;
        struct trie_node* cur = node_at(data, size, current);
        if (!cur) return 0;
        uint32_t child = load_off(&cur->children);
        if (!child) return 0;
        uint32_t next = find_sibling(data, size, child, remaining, (uint32_t)len);
        if (!next) return 0;
        current = next;
        if (!want_subtree) return current;
        remaining = sep + 1;
    }
    return 0;
}

static void bump_serial(struct prop_area_hdr* area) {
    uint32_t s = __atomic_load_n(&area->serial, __ATOMIC_RELAXED);
    __atomic_store_n(&area->serial, s + 1, __ATOMIC_RELEASE);
    futex_wake(&area->serial);
}

static char* area_data(struct prop_area_hdr* area) {
    return (char*)area + AREA_HEADER;
}

static char* dirty_area(struct prop_area_hdr* area) {
    return area_data(area) + TRIE_HEADER;
}

static int update_in_place(struct prop_area_hdr* area, struct prop_info_hdr* pi,
                           const char* value, size_t len) {
    if (len >= PROP_VALUE_MAX) return -1;
    uint32_t serial = __atomic_load_n(&pi->serial, __ATOMIC_RELAXED);
    if (serial & PROP_LONG_FLAG) return -2;
    uint32_t old_len = serial >> 24;
    if (old_len >= PROP_VALUE_MAX) old_len = PROP_VALUE_MAX - 1;

    char* dirty = dirty_area(area);
    memcpy(dirty, pi->value, old_len);
    dirty[old_len] = 0;
    __atomic_thread_fence(__ATOMIC_RELEASE);

    serial |= 1;
    __atomic_store_n(&pi->serial, serial, __ATOMIC_RELAXED);
    memcpy(pi->value, value, len);
    pi->value[len] = 0;
    uint32_t next = ((uint32_t)len << 24) | ((serial + 1) & 0xffffffu);
    __atomic_store_n(&pi->serial, next, __ATOMIC_RELEASE);
    futex_wake(&pi->serial);
    bump_serial(area);
    return 0;
}

/* Allocate a new prop_info in an area whose trie already has room for `name`. */
static int add_to_area(struct prop_area_hdr* area, size_t file_size,
                       const char* name, const char* value, size_t len) {
    if (len >= PROP_VALUE_MAX) return -1;
    uint32_t size = data_size_of(area, file_size);
    char* data = area_data(area);
    uint32_t node_off = find_trie_node(data, size, name);
    if (!node_off) return -2;
    struct trie_node* node = node_at(data, size, node_off);
    if (!node) return -1;

    size_t namelen = strlen(name);
    size_t total = sizeof(struct prop_info_hdr) + namelen + 1;
    total = (total + 3u) & ~(size_t)3u;
    uint32_t used = area->bytes_used;
    if (used > size || total > size - used) return -1;
    if (sizeof(struct prop_info_hdr) != 96) {
        log_line("resetprop: unexpected prop_info size %zu\n", sizeof(struct prop_info_hdr));
        return -1;
    }

    char* p = data + used;
    memset(p, 0, sizeof(struct prop_info_hdr));
    struct prop_info_hdr* info = (struct prop_info_hdr*)p;
    __atomic_store_n(&info->serial, (uint32_t)len << 24, __ATOMIC_RELAXED);
    memcpy(info->value, value, len);
    info->value[len] = 0;
    memcpy(p + sizeof(struct prop_info_hdr), name, namelen);
    p[sizeof(struct prop_info_hdr) + namelen] = 0;

    area->bytes_used = used + (uint32_t)total;
    __atomic_store_n(&node->prop, used, __ATOMIC_RELEASE);
    bump_serial(area);
    return 0;
}

static int clear_in_area(struct prop_area_hdr* area, size_t file_size, const char* name) {
    uint32_t size = data_size_of(area, file_size);
    uint32_t node_off = find_trie_node(area_data(area), size, name);
    if (!node_off) return -1;
    struct trie_node* node = node_at(area_data(area), size, node_off);
    if (!node) return -1;
    __atomic_store_n(&node->prop, 0u, __ATOMIC_RELEASE);
    bump_serial(area);
    return 0;
}

static int legal_name(const char* name) {
    size_t n = strlen(name);
    if (n < 1 || n > 255) return 0;
    if (name[0] == '.' || name[n - 1] == '.') return 0;
    for (size_t i = 0; i < n; i++) {
        char c = name[i];
        if (c == '.') {
            if (name[i - 1] == '.') return 0;
            continue;
        }
        if (c == '_' || c == '-' || c == '@' || c == ':') continue;
        if (c >= 'a' && c <= 'z') continue;
        if (c >= 'A' && c <= 'Z') continue;
        if (c >= '0' && c <= '9') continue;
        return 0;
    }
    return 1;
}

/*
 * Open the area file that backs `pi` read-write and return its mapping, the
 * offset of `pi` in that mapping and the area header.
 */
static int map_area(const struct prop_info_hdr* pi, void** base_out, size_t* size_out,
                    size_t* pi_off_out, struct prop_area_hdr** area_out) {
    struct mapping m;
    if (mapping_for(pi, &m) != 0) {
        LOG("resetprop: no file mapping for %p\n", (const void*)pi);
        return -1;
    }
    int fd = open(m.path, O_RDWR | O_CLOEXEC | O_NOFOLLOW);
    if (fd < 0) {
        LOG("resetprop: open %s: %s\n", m.path, strerror(errno));
        return -1;
    }
    struct stat st;
    if (fstat(fd, &st) < 0 || st.st_size < (off_t)(AREA_HEADER + sizeof(struct prop_info_hdr))) {
        close(fd);
        LOG("resetprop: %s: bad area size\n", m.path);
        return -1;
    }
    void* base = mmap(NULL, (size_t)st.st_size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    close(fd);
    if (base == MAP_FAILED) {
        LOG("resetprop: mmap %s: %s\n", m.path, strerror(errno));
        return -1;
    }
    size_t pi_off = m.offset + (size_t)((const char*)pi - m.start);
    if (pi_off + sizeof(struct prop_info_hdr) > (size_t)st.st_size) {
        munmap(base, (size_t)st.st_size);
        LOG("resetprop: %s: prop_info outside file\n", m.path);
        return -1;
    }
    struct prop_area_hdr* area = (struct prop_area_hdr*)base;
    if (__atomic_load_n(&area->magic, __ATOMIC_RELAXED) != AREA_MAGIC) {
        munmap(base, (size_t)st.st_size);
        LOG("resetprop: %s: not a property area\n", m.path);
        return -1;
    }
    *base_out = base;
    *size_out = (size_t)st.st_size;
    *pi_off_out = pi_off;
    *area_out = area;
    return 0;
}

static int set_property(const char* name, const char* value) {
    if (!legal_name(name)) {
        log_line("resetprop: illegal property name: %s\n", name);
        return -1;
    }
    size_t len = strlen(value);
    const struct prop_info_hdr* cpi = (const struct prop_info_hdr*)__system_property_find(name);
    if (!cpi) {
        /* Let property_service allocate the entry (and pick its area/context). */
        int rc = __system_property_set(name, value);
        LOG("resetprop: add %s=%s via property_service rc=%d\n", name, value, rc);
        return rc;
    }

    void* base = NULL;
    size_t size = 0, pi_off = 0;
    struct prop_area_hdr* area = NULL;
    if (map_area(cpi, &base, &size, &pi_off, &area) != 0) {
        int rc = __system_property_set(name, value);
        LOG("resetprop: map failed, set %s via property_service rc=%d\n", name, rc);
        return rc;
    }
    struct prop_info_hdr* pi = (struct prop_info_hdr*)((char*)base + pi_off);
    int rc = update_in_place(area, pi, value, len);
    if (rc == -2) {
        /* A long ro.* value cannot be shortened in place: clear the trie pointer
         * and allocate a fresh short entry in the same area. */
        LOG("resetprop: %s is a long value, replacing\n", name);
        rc = clear_in_area(area, size, name);
        if (rc == 0) rc = add_to_area(area, size, name, value, len);
    }
    if (rc != 0 && !strncmp(name, "ro.", 3)) {
        log_line("resetprop: cannot set %s\n", name);
    }
    if (rc != 0 && strncmp(name, "ro.", 3) != 0) {
        int svc = __system_property_set(name, value);
        LOG("resetprop: direct set failed; property_service rc=%d\n", svc);
        rc = svc;
    }
    munmap(base, size);
    if (rc == 0) LOG("resetprop: set %s=%s\n", name, value);
    return rc;
}

static int delete_property(const char* name) {
    if (!legal_name(name)) return -1;
    const struct prop_info_hdr* cpi = (const struct prop_info_hdr*)__system_property_find(name);
    if (!cpi) return 0;

    void* base = NULL;
    size_t size = 0, pi_off = 0;
    struct prop_area_hdr* area = NULL;
    if (map_area(cpi, &base, &size, &pi_off, &area) != 0) return -1;
    int rc = update_in_place(area, (struct prop_info_hdr*)((char*)base + pi_off), "", 0);
    if (rc == -2) rc = clear_in_area(area, size, name);
    munmap(base, size);
    if (rc == 0) LOG("resetprop: delete %s\n", name);
    return rc;
}

static int get_property(const char* name) {
    char value[PROP_VALUE_MAX];
    int len = __system_property_get(name, value);
    if (len <= 0) return 1;
    fputs(value, stdout);
    fputc('\n', stdout);
    return 0;
}

static int set_file(const char* path) {
    FILE* f = fopen(path, "re");
    if (!f) {
        log_line("resetprop: open %s: %s\n", path, strerror(errno));
        return -1;
    }
    char* line = NULL;
    size_t cap = 0;
    ssize_t got;
    int rc = 0;
    while ((got = getline(&line, &cap, f)) >= 0) {
        while (got > 0 && (line[got - 1] == '\n' || line[got - 1] == '\r')) line[--got] = 0;
        if (got == 0 || line[0] == '#') continue;
        char* eq = strchr(line, '=');
        if (!eq) continue;
        *eq = 0;
        if (set_property(line, eq + 1) != 0) rc = 1;
    }
    free(line);
    fclose(f);
    return rc;
}

static void usage(const char* prog) {
    fprintf(stderr,
            "resetprop - system property editor for GsiBoot\n"
            "Usage: %s [flags] [options...]\n"
            "  NAME                print a property\n"
            "  NAME VALUE          set a property\n"
            "  -n NAME VALUE       set directly in the property area\n"
            "  -d, --delete NAME   delete a property (empty value)\n"
            "  --file FILE         set every KEY=VALUE line in FILE\n"
            "  -v                  verbose\n",
            prog);
}

int main(int argc, char** argv) {
    int i = 1;
    int del = 0;
    const char* file = NULL;
    for (; i < argc; i++) {
        const char* a = argv[i];
        if (!strcmp(a, "-v") || !strcmp(a, "--verbose")) verbose = 1;
        else if (!strcmp(a, "-n")) continue;
        else if (!strcmp(a, "-d") || !strcmp(a, "--delete")) del = 1;
        else if (!strcmp(a, "-h") || !strcmp(a, "--help")) { usage(argv[0]); return 0; }
        else if (!strcmp(a, "--file")) {
            if (++i >= argc) { usage(argv[0]); return 2; }
            file = argv[i];
        } else if (a[0] == '-' && a[1] != 0) {
            usage(argv[0]);
            return 2;
        } else break;
    }

    if (file) return set_file(file) == 0 ? 0 : 1;

    int left = argc - i;
    if (del) {
        if (left != 1) { usage(argv[0]); return 2; }
        return delete_property(argv[i]) == 0 ? 0 : 1;
    }
    if (left == 0) {
        usage(argv[0]);
        return 2;
    }
    if (left == 1) return get_property(argv[i]);
    if (left == 2) return set_property(argv[i], argv[i + 1]) == 0 ? 0 : 1;
    usage(argv[0]);
    return 2;
}
