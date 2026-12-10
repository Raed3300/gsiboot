// Writes /apex/apex-info-list.xml for the APEXes that are actually mounted under
// /apex, so the guest's linkerconfig describes the guest's own library set and not
// the host's. Reads name (field 1), version (field 2) and provideSharedApexLibs
// (field 11) from each apex_manifest.pb (protobuf wire format).
//
// Each entry's modulePath must be a real, parseable container: PackageManagerService
// opens it at boot. gsi_prepare.sh writes <mapdir>/<module> containing the path of the
// image's container file (file names need not match module names); modules without a
// mapping (host-only bind-ins, Android 17 containers) are left out entirely.
#include <dirent.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static const char *g_mapdir = "/postinstall/data/local/tmp/gsiboot/apex_map";

static int varint(const unsigned char **p, const unsigned char *e, uint64_t *v) {
    *v = 0;
    for (int shift = 0; *p < e && shift < 64; shift += 7) {
        unsigned char b = *(*p)++;
        *v |= (uint64_t)(b & 0x7f) << shift;
        if (!(b & 0x80)) return 1;
    }
    return 0;
}

int main(int argc, char **argv) {
    if (argc > 1) g_mapdir = argv[1];
    DIR *d = opendir("/apex");
    if (!d) { perror("apexinfo: /apex"); return 1; }
    printf("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<apex-info-list>\n");
    struct dirent *de;
    while ((de = readdir(d))) {
        if (de->d_name[0] == '.' || strchr(de->d_name, '@')) continue;
        char path[512];
        snprintf(path, sizeof path, "/apex/%s/apex_manifest.pb", de->d_name);
        FILE *f = fopen(path, "rb");
        if (!f) continue;
        unsigned char buf[65536];
        size_t n = fread(buf, 1, sizeof buf, f);
        fclose(f);
        const unsigned char *p = buf, *e = buf + n;
        char name[256] = "";
        uint64_t version = 0, shared = 0;
        while (p < e) {
            uint64_t tag, v;
            if (!varint(&p, e, &tag)) break;
            int wt = tag & 7;
            unsigned field = tag >> 3;
            if (wt == 0) {
                if (!varint(&p, e, &v)) break;
                if (field == 2) version = v;
                else if (field == 11) shared = v;
            } else if (wt == 2) {
                if (!varint(&p, e, &v) || p + v > e) break;
                if (field == 1 && v < sizeof name) { memcpy(name, p, v); name[v] = 0; }
                p += v;
            } else if (wt == 1) p += 8;
            else if (wt == 5) p += 4;
            else break;
        }
        if (!name[0]) continue;
        char mappath[600], real[512] = "";
        snprintf(mappath, sizeof mappath, "%s/%s", g_mapdir, name);
        FILE *mf = fopen(mappath, "r");
        if (mf) {
            if (fgets(real, sizeof real, mf)) {
                size_t L = strlen(real);
                while (L && (real[L - 1] == '\n' || real[L - 1] == '\r')) real[--L] = 0;
            }
            fclose(mf);
        }
        if (!real[0] || access(real, F_OK) != 0) {
            fprintf(stderr, "apexinfo: %s has no Android 15 container; skipped\n", name);
            continue;
        }
        printf("<apex-info moduleName=\"%s\" modulePath=\"%s\" "
               "preinstalledModulePath=\"%s\" versionCode=\"%llu\" versionName=\"\" "
               "isFactory=\"true\" isActive=\"true\" lastUpdateMillis=\"1640995200\" "
               "provideSharedApexLibs=\"%s\" partition=\"SYSTEM\">\n</apex-info>\n",
               name, real, real, (unsigned long long)version, shared ? "true" : "false");
    }
    closedir(d);
    printf("</apex-info-list>\n");
    return 0;
}
