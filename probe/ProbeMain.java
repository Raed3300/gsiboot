import java.lang.reflect.Method;

/**
 * Run by the guest with the zygote's exact classpath, before the zygote itself.
 * ART's "NoClassDefFoundError: Class not found using the boot class loader; no stack trace
 * available" does not name the class. Loading classes through reflection does: getDeclared*()
 * resolves every type in the signatures and reports the missing one.
 */
public class ProbeMain {
    static final String[] CLASSES = {
        "android.app.SystemServiceRegistry",
        "android.net.ConnectivityFrameworkInitializer",
        "android.app.job.JobSchedulerFrameworkInitializer",
        "android.app.blob.BlobStoreManagerFrameworkInitializer",
        "android.bluetooth.BluetoothFrameworkInitializer",
        "android.nfc.NfcFrameworkInitializer",
        "android.telephony.TelephonyFrameworkInitializer",
        "android.app.appsearch.AppSearchManagerFrameworkInitializer",
        "android.app.appsearch.AppSearchManager",
        "android.health.connect.HealthServicesInitializer",
        "android.net.wifi.WifiFrameworkInitializer",
        "android.os.StatsFrameworkInitializer",
        "android.content.rollback.RollbackManagerFrameworkInitializer",
        "android.media.MediaFrameworkPlatformInitializer",
        "android.media.MediaFrameworkInitializer",
        "android.app.role.RoleFrameworkInitializer",
        "android.scheduling.SchedulingFrameworkInitializer",
        "android.app.sdksandbox.SdkSandboxManagerFrameworkInitializer",
        "android.adservices.AdServicesFrameworkInitializer",
        "android.uwb.UwbFrameworkInitializer",
        "android.safetycenter.SafetyCenterFrameworkInitializer",
        "android.net.ConnectivityFrameworkInitializerTiramisu",
        "android.nearby.NearbyFrameworkInitializer",
        "android.ondevicepersonalization.OnDevicePersonalizationFrameworkInitializer",
        "android.devicelock.DeviceLockFrameworkInitializer",
        "android.system.virtualmachine.VirtualizationFrameworkInitializer",
        "android.provider.ProviderFrameworkInitializer",
        "android.app.ecm.EnhancedConfirmationFrameworkInitializer",
        "android.os.ProfilingFrameworkInitializer",
        "android.webkit.WebViewBootstrapFrameworkInitializer",
        "com.samsung.android.lifeguard.LifeGuardManagerFrameworkInitializer",
        "com.samsung.android.shell.ShellFrameworkInitializer",
    };

    static void describe(String label, Throwable t) {
        System.out.println(label + " -> " + t);
        for (Throwable c = t.getCause(); c != null; c = c.getCause()) {
            System.out.println("    caused by " + c);
        }
    }

    public static void main(String[] args) {
        for (String name : CLASSES) {
            try {
                Class<?> c = Class.forName(name, false, null);
                c.getDeclaredMethods();
                c.getDeclaredFields();
                c.getDeclaredConstructors();
                c.getInterfaces();
                c.getSuperclass();
                System.out.println("OK    " + name);
            } catch (Throwable t) {
                describe("FAIL  " + name, t);
            }
        }
        // The real trigger: initialise the registry itself (runs every initializer).
        try {
            Class.forName("android.app.SystemServiceRegistry", true, null);
            System.out.println("SystemServiceRegistry initialised");
        } catch (Throwable t) {
            describe("SystemServiceRegistry init failed", t);
        }
        // Each initializer method on its own, to see which one throws.
        for (String name : CLASSES) {
            if (!name.endsWith("Initializer")) continue;
            try {
                Class<?> c = Class.forName(name, true, null);
                Method m = null;
                try { m = c.getDeclaredMethod("registerServiceWrappers"); } catch (NoSuchMethodException e) {
                    try { m = c.getDeclaredMethod("initialize"); } catch (NoSuchMethodException e2) { /* none */ }
                }
                System.out.println("      " + name + " entry: " + (m == null ? "none" : m.getName()));
            } catch (Throwable t) {
                describe("INIT  " + name, t);
            }
        }
        System.exit(0);
    }
}
