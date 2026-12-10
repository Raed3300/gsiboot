// renamesoname <in.so> <out.so> <old-soname> <new-soname>
// Copies an ELF64 shared library, rewriting its DT_SONAME string in place. The new
// name must have the same length as the old one (the string table is not resized).
#include <elf.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static unsigned char *slurp(const char *path, size_t *len) {
    FILE *f = fopen(path, "rb");
    if (!f) { perror(path); return NULL; }
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    unsigned char *b = malloc(n);
    if (fread(b, 1, n, f) != (size_t)n) { fclose(f); free(b); return NULL; }
    fclose(f);
    *len = n;
    return b;
}

static long vaddr_to_off(const unsigned char *b, size_t len, unsigned long va) {
    const Elf64_Ehdr *eh = (const Elf64_Ehdr *)b;
    const Elf64_Phdr *ph = (const Elf64_Phdr *)(b + eh->e_phoff);
    for (int i = 0; i < eh->e_phnum; i++)
        if (ph[i].p_type == PT_LOAD && va >= ph[i].p_vaddr && va < ph[i].p_vaddr + ph[i].p_filesz)
            return ph[i].p_offset + (va - ph[i].p_vaddr);
    (void)len;
    return -1;
}

int main(int argc, char **argv) {
    if (argc != 5) { fprintf(stderr, "usage: %s in out old new\n", argv[0]); return 2; }
    if (strlen(argv[3]) != strlen(argv[4])) { fprintf(stderr, "old and new soname must be the same length\n"); return 2; }
    size_t len;
    unsigned char *b = slurp(argv[1], &len);
    if (!b || len < sizeof(Elf64_Ehdr) || memcmp(b, ELFMAG, SELFMAG) || b[EI_CLASS] != ELFCLASS64) {
        fprintf(stderr, "not an ELF64 file\n");
        return 1;
    }
    const Elf64_Ehdr *eh = (const Elf64_Ehdr *)b;
    const Elf64_Phdr *ph = (const Elf64_Phdr *)(b + eh->e_phoff);
    unsigned long strtab = 0, soname = (unsigned long)-1;
    int found = 0;
    for (int i = 0; i < eh->e_phnum; i++) {
        if (ph[i].p_type != PT_DYNAMIC) continue;
        const Elf64_Dyn *d = (const Elf64_Dyn *)(b + ph[i].p_offset);
        for (; d->d_tag != DT_NULL; d++) {
            if (d->d_tag == DT_STRTAB) strtab = d->d_un.d_ptr;
            else if (d->d_tag == DT_SONAME) soname = d->d_un.d_val;
        }
        found = 1;
    }
    if (!found || soname == (unsigned long)-1) { fprintf(stderr, "no DT_SONAME\n"); return 1; }
    long off = vaddr_to_off(b, len, strtab);
    if (off < 0) { fprintf(stderr, "cannot map DT_STRTAB\n"); return 1; }
    char *s = (char *)b + off + soname;
    if (strcmp(s, argv[3]) != 0) { fprintf(stderr, "soname is '%s', expected '%s'\n", s, argv[3]); return 1; }
    memcpy(s, argv[4], strlen(argv[4]));
    FILE *o = fopen(argv[2], "wb");
    if (!o || fwrite(b, 1, len, o) != len) { perror(argv[2]); return 1; }
    fclose(o);
    return 0;
}
