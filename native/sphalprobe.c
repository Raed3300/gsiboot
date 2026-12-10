// Loads vendor graphics libraries through the guest's own linker namespaces and
// prints the dynamic linker's real error for each. libvndksupport's wrapper
// swallows dlerror(), so this talks to the linker directly:
//   android_get_exported_namespace("sphal") + android_dlopen_ext(USE_NAMESPACE).
// Run inside the guest from /system/bin so it lands in the same linker section as
// surfaceflinger.
#include <android/dlext.h>
#include <dlfcn.h>
#include <stdio.h>
#include <string.h>

typedef struct android_namespace_t android_namespace_t;

static void try_ns(const char *label, android_namespace_t *ns, const char *name) {
    android_dlextinfo ext;
    memset(&ext, 0, sizeof ext);
    ext.flags = ANDROID_DLEXT_USE_NAMESPACE;
    ext.library_namespace = ns;
    dlerror();
    void *h = android_dlopen_ext(name, RTLD_NOW | RTLD_LOCAL, &ext);
    const char *err = h ? NULL : dlerror();
    printf("[%s] %s: %s%s\n", label, name, h ? "OK" : "FAIL ", err ? err : (h ? "" : "(no dlerror)"));
    fflush(stdout);
}

int main(void) {
    // android_get_exported_namespace lives in libdl_android.so, not libdl.so.
    void *dla = dlopen("libdl_android.so", RTLD_NOW);
    android_namespace_t *(*get_ns)(const char *) = dla
        ? (android_namespace_t * (*)(const char *)) dlsym(dla, "android_get_exported_namespace")
        : NULL;
    if (!get_ns) { printf("android_get_exported_namespace not found (%s)\n", dla ? "no symbol" : dlerror()); return 1; }
    const char *names[] = {"sphal", "vndk", "default", "rs", NULL};
    for (int i = 0; names[i]; i++)
        printf("namespace %s: %s\n", names[i], get_ns(names[i]) ? "exists" : "MISSING");

    android_namespace_t *sphal = get_ns("sphal");
    static const char *libs[] = {
        "libcutils.so", "libz.so", "libc++.so", "libgsl.so", "libadreno_utils.so",
        "libllvm-glnext.so", "libEGL_adreno.so", "libGLESv2_adreno.so", "eglSubDriverAndroid.so", NULL};
    for (int i = 0; libs[i]; i++) try_ns("sphal", sphal, libs[i]);
    // Absolute paths bypass the search-path lookup and show permitted-path problems.
    try_ns("sphal-abs", sphal, "/vendor/lib64/libgsl.so");
    try_ns("sphal-abs", sphal, "/vendor/lib64/egl/libEGL_adreno.so");
    // Same loads from the default namespace, to see whether the failure is namespace-specific.
    try_ns("default", NULL, "/vendor/lib64/libgsl.so");

    // Can the guest see the host's HAL services? SurfaceFlinger picks the AIDL composer
    // only if AServiceManager_isDeclared() says it is declared.
    void *bn = dlopen("libbinder_ndk.so", RTLD_NOW);
    if (!bn) { printf("libbinder_ndk.so: FAIL %s\n", dlerror()); return 0; }
    typedef int (*is_declared_fn)(const char *);
    typedef void *(*check_fn)(const char *);
    is_declared_fn is_declared = (is_declared_fn)dlsym(bn, "AServiceManager_isDeclared");
    check_fn check = (check_fn)dlsym(bn, "AServiceManager_checkService");
    static const char *svc[] = {
        "android.hardware.graphics.composer3.IComposer/default",
        "android.hardware.graphics.allocator.IAllocator/default",
        "android.hardware.power.IPower/default",
        "SurfaceFlinger", "activity", NULL};
    for (int i = 0; svc[i]; i++)
        printf("service %-58s isDeclared=%d check=%p\n", svc[i],
               is_declared ? is_declared(svc[i]) : -1, check ? check(svc[i]) : NULL);
    return 0;
}
