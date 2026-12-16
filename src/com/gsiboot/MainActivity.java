package com.gsiboot;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.gsiboot.Widgets.Icon;
import com.gsiboot.Widgets.M3Switch;
import com.gsiboot.Widgets.MorphButton;

public class MainActivity extends Activity {
    private static final int PICK_SYSTEM = 1, PICK_OVERLAY = 2, PICK_EXPORT = 3, PICK_IMPORT = 4,
            PICK_SOURCES = 5, PICK_DIAGNOSTICS = 6, PICK_BACKUP_IMPORT = 7, PICK_SLOT_IMPORT = 8,
            PICK_SLOT_EXPORT = 9;
    private static final String S = Root.STAGE;
    private static final int PAGES = 5;
    private static final int GUEST_PAGES = 3;

    private M3 m;
    private final ScrollView[] scrolls = new ScrollView[PAGES];
    private final int[] scrollPos = new int[PAGES];
    private Widgets.NavBar nav;
    private int page = -1;
    private boolean guest;

    // Boot page
    private GradientDrawable heroBg;
    private Widgets.Cookie cookie;
    private TextView heroChip, heroTitle, heroSub;
    private final List<TextView> heroTexts = new ArrayList<>();
    private final List<TextView> heroLabels = new ArrayList<>();
    private final Map<String, TextView> stats = new LinkedHashMap<>();
    private Widgets.Wavy wavy;
    private MorphButton bootBtn, returnBtn, setupBtn, tempBtn;
    private M3Switch shareMedia, permissive;
    private EditText timeoutSec, sizeGb;
    private TextView logView;
    private ScrollView logScroll;

    // Library page
    private Picker imagePick, udPick, profilePick;
    private TextView imageInfo;
    private LinearLayout imageManager, udataManager, backupManager;
    private TextView storageSummary;
    private Picker backupPick;

    // Boot profiles
    private Picker bootProfilePick;
    private TextView bootProfileStatus;
    private TextView bootResultView, bootHistoryView;
    private LinearLayout slotsBox;
    private TextView slotsUsageView, hostAppsStatus;
    private M3Switch autoSnapshot;
    private Picker slotPick;
    private M3Switch autoPrune;
    private Picker languagePick;

    // Catalog page
    private LinearLayout catalogList, catalogSources;
    private TextView catalogStatus;
    private EditText catalogSearchBox;
    private M3Switch catalogVerified;
    private final List<Sources.Entry> catalogEntries = new ArrayList<>();
    private String catalogQuery = "";
    private boolean catalogVerifiedOnly;
    private boolean downloadRunning;
    private LinearLayout queueBox;
    private TextView queueStatus;
    private M3Switch queueWifiOnly;
    private boolean queueUiLock;
    private ConnectivityManager.NetworkCallback networkCallback;

    // Settings page
    private Picker rootPick;
    private TextView busyboxStatus, shizukuStatus, rootTestStatus;
    private boolean busyboxReady;
    private boolean busyboxStaged;
    private boolean catalogLoading;
    private boolean settingsLock;

    // Diagnostics and downloads
    private final StringBuilder history = new StringBuilder();
    private File logFile;
    private BroadcastReceiver downloadReceiver;

    // Guest UI
    private final ScrollView[] guestScrolls = new ScrollView[GUEST_PAGES];
    private final int[] guestScrollPos = new int[GUEST_PAGES];
    private Widgets.NavBar guestNav;
    private int guestPage = -1;
    private TextView guestStatus, guestRootStatus, guestRootHint;
    private LinearLayout guestApps, guestRequests, guestAudit, guestDenials;
    private M3Switch guestShowSystem, guestTheme;
    private boolean guestAppsLoading;
    private String slotExportName;

    // Fixes page: overlay library (assets/overlay_library.txt): fix id -> switch, and the one-tap bundles.
    private final Map<String, M3Switch> fixBoxes = new LinkedHashMap<>();
    private final Map<String, String> fixRequires = new HashMap<>();
    private final Map<String, View> fixRows = new HashMap<>();
    private final Map<String, String> fixHay = new HashMap<>();
    private final List<String[]> bundles = new ArrayList<>();
    private final List<Object[]> chips = new ArrayList<>();
    private final List<Runnable> headerUpdaters = new ArrayList<>();
    private final List<Runnable> groupFilters = new ArrayList<>();
    private TextView fixSummary;
    private String filter = "";
    private boolean fixLock;

    private SharedPreferences prefs;
    private Uri pendingOverlay;
    private volatile boolean busy;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(L.localized(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        L.set(this);
        prefs = getSharedPreferences("gsiboot", MODE_PRIVATE);
        guest = GuestMode.isGuest(this);
        Root.init(this);
        logFile = new File(getFilesDir(), "last-boot.log");
        if (logFile.length() > (2L << 20)) logFile.delete();
        m = new M3(this);
        if (guest) {
            buildGuestUi();
            guestRefresh();
        } else {
            buildUi();
            registerDownloadReceiver();
            registerNetworkWatcher();
            requestNotificationPermission();
            refresh();
            checkBootResult();
            loadBootDiag();
            refreshHostApps();
            refreshQueueUi();
            if (!prefs.getBoolean("onboarded", false)) maybeOnboard();
        }
    }

    @Override protected void onDestroy() {
        if (downloadReceiver != null) {
            try { unregisterReceiver(downloadReceiver); } catch (Exception ignored) {}
            downloadReceiver = null;
        }
        if (networkCallback != null) {
            try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
            networkCallback = null;
        }
        super.onDestroy();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 90);
        }
    }

    private void registerDownloadReceiver() {
        downloadReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                String state = intent.getStringExtra(DownloadService.EXTRA_STATE);
                String text = intent.getStringExtra(DownloadService.EXTRA_TEXT);
                if (text != null) log(text);
                if (DownloadService.STATE_PROGRESS.equals(state)) {
                    downloadRunning = true;
                    if (catalogStatus != null) setText(catalogStatus, text);
                    refreshQueueUi();
                } else if (DownloadService.STATE_QUEUED.equals(state)) {
                    if (text != null) toast(text);
                    refreshQueueUi();
                } else if (DownloadService.STATE_WAITING.equals(state)) {
                    downloadRunning = false;
                    if (catalogStatus != null) setText(catalogStatus, text);
                    refreshQueueUi();
                } else if (DownloadService.STATE_PAUSED.equals(state)) {
                    downloadRunning = false;
                    if (text != null) toast(text);
                    refreshQueueUi();
                } else if (DownloadService.STATE_DONE.equals(state)) {
                    downloadRunning = false;
                    toast(text == null ? "Download complete" : text);
                    loadCatalog();
                    refreshQueueUi();
                    renderCatalog();
                    refresh();
                } else if (DownloadService.STATE_CANCELLED.equals(state)
                        || DownloadService.STATE_ERROR.equals(state)) {
                    downloadRunning = false;
                    toast(text == null ? state : text);
                    refreshQueueUi();
                    renderCatalog();
                    refresh();
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadService.ACTION_UPDATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(downloadReceiver, filter);
    }

    private void registerNetworkWatcher() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null || networkCallback != null) return;
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    runOnUiThread(() -> {
                        if (!prefs.getBoolean(DownloadQueue.PAUSED_KEY, false)) DownloadService.pump(MainActivity.this);
                        refreshQueueUi();
                    });
                }
                @Override public void onLost(Network network) {
                    runOnUiThread(MainActivity.this::refreshQueueUi);
                }
            };
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ small builders

    private LinearLayout.LayoutParams lp(int w, int h, float topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = m.dp(topDp);
        return p;
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card(int color, float radius, float padDp) {
        LinearLayout c = vertical();
        c.setBackground(m.shape(color, radius));
        c.setPadding(m.dp(padDp), m.dp(padDp), m.dp(padDp), m.dp(padDp));
        return c;
    }

    private TextView section(String t) {
        TextView v = m.text(t, 20, m.onSurface, 750);
        v.setPadding(m.dp(4), 0, 0, 0);
        return v;
    }

    private LinearLayout pageBox() {
        LinearLayout c = vertical();
        // Keep text lines readable on tablets and in landscape instead of stretching edge to edge.
        int screen = getResources().getDisplayMetrics().widthPixels;
        int side = Math.max(m.dp(20), (screen - m.dp(780)) / 2);
        c.setPadding(side, m.dp(24), side, m.dp(28));
        return c;
    }

    private void header(LinearLayout c, String kicker, String title, String sub) {
        TextView k = m.text(kicker, 12, m.primary, 800);
        k.setLetterSpacing(0.16f);
        c.addView(k);
        c.addView(m.display(title), lp(-2, -2, 4));
        TextView s = m.body(sub);
        s.setTextSize(15);
        c.addView(s, lp(-2, -2, 6));
    }

    private MorphButton btn(String label, int style, Icon icon, View.OnClickListener l) {
        return Widgets.button(m, label, style, icon, l);
    }

    private EditText field(String text, int inputType, int widthDp) {
        EditText e = new EditText(this);
        e.setInputType(inputType);
        setText(e, text);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTypeface(m.tf(500));
        e.setTextColor(m.onSurface);
        e.setHintTextColor(m.onSurfaceVariant);
        e.setBackground(m.outlined(0, m.outline, 16, 1));
        e.setPadding(m.dp(16), m.dp(12), m.dp(16), m.dp(12));
        e.setMinWidth(m.dp(widthDp));
        e.setGravity(Gravity.CENTER_VERTICAL);
        return e;
    }

    private LinearLayout switchRow(String title, String sub, M3Switch sw) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = vertical();
        col.addView(m.text(title, 16, m.onSurface, 600));
        if (sub != null) col.addView(m.body(sub), lp(-2, -2, 2));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.leftMargin = m.dp(16);
        row.addView(sw, sp);
        row.setOnClickListener(v -> sw.performClick());
        return row;
    }

    private void toast(String s) { Toast.makeText(this, L.t(s), Toast.LENGTH_SHORT).show(); }

    private void toastf(String pattern, Object... args) {
        Toast.makeText(this, L.f(pattern, args), Toast.LENGTH_SHORT).show();
    }

    /** Sets a label and localizes it; direct setText calls bypass M3.text. */
    private void setText(TextView v, CharSequence s) {
        if (v == null) return;
        v.setText(L.t(s));
        if (L.rtl()) v.setTextDirection(View.TEXT_DIRECTION_RTL);
    }

    private void setHint(EditText e, String s) {
        if (e == null) return;
        e.setHint(L.t(s));
        if (L.rtl()) e.setTextDirection(View.TEXT_DIRECTION_RTL);
    }

    /** Language chooser used on host and guest Settings. */
    private View languageCard() {
        LinearLayout c = vertical();
        c.addView(section("Language"), lp(-2, -2, 24));
        LinearLayout lc = card(m.containerLow, 28, 18);
        languagePick = new Picker("Language", this::applyLanguagePick);
        languagePick.set(Arrays.asList(L.NAMES), L.name(L.isSystem() ? L.SYSTEM : L.tag()));
        lc.addView(languagePick.view, new LinearLayout.LayoutParams(-1, -2));
        lc.addView(m.body("Choose the language for GsiBoot. Arabic lays the interface out right to left. "
                + "System language follows the phone."), lp(-1, -2, 12));
        c.addView(lc, lp(-1, -2, 10));
        return c;
    }

    private void applyLanguagePick() {
        if (languagePick == null) return;
        String label = languagePick.get();
        for (int i = 0; i < L.NAMES.length; i++) {
            if (L.NAMES[i].equals(label)) {
                prefs.edit().putString("uiLang", L.TAGS[i]).apply();
                toast("Language saved");
                recreate();
                return;
            }
        }
    }

    // ------------------------------------------------------------------ dialogs (M3: 28 dp container, text buttons)

    private Dialog dialog(String title, String message, View content, String ok, Runnable onOk, String cancel) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = vertical();
        box.setLayoutDirection(L.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        box.setBackground(m.shape(m.containerHigh, 28));
        box.setPadding(m.dp(24), m.dp(24), m.dp(24), m.dp(16));
        if (title != null) box.addView(m.text(title, 24, m.onSurface, 700));
        if (message != null) {
            TextView t = m.body(message);
            t.setTextSize(15);
            box.addView(t, lp(-1, -2, 14));
        }
        if (content != null) box.addView(content, lp(-1, -2, 16));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        if (cancel != null) row.addView(btn(cancel, Widgets.TEXT, null, v -> d.dismiss()), new LinearLayout.LayoutParams(-2, m.dp(44)));
        if (ok != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, m.dp(44));
            p.leftMargin = m.dp(8);
            row.addView(btn(ok, Widgets.TEXT, null, v -> { d.dismiss(); if (onOk != null) onOk.run(); }), p);
        }
        box.addView(row, lp(-1, -2, 20));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - m.dp(48), m.dp(560));
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
        return d;
    }

    private void confirm(String msg, Runnable ok) {
        dialog("Are you sure?", msg, null, "Continue", ok, "Cancel");
    }

    private interface NameCb { void got(String name); }

    private void ask(String title, String def, NameCb cb) {
        EditText e = field(def, InputType.TYPE_CLASS_TEXT, 0);
        e.setSelectAllOnFocus(true);
        dialog(title, null, e, "OK", () -> {
            String n = clean(e.getText().toString());
            if (!n.isEmpty()) cb.got(n);
        }, "Cancel");
    }

    private interface IntCb { void got(int value); }

    private void askGrowGb(String name) {
        if (name == null || name.isEmpty()) { toast("Select a userdata partition first"); return; }
        EditText e = field("4", InputType.TYPE_CLASS_NUMBER, 0);
        e.setSelectAllOnFocus(true);
        dialog("Grow by (GB)", L.f("Resize userdata '%s' offline. The guest must be returned to the host first.", name),
                e, "Resize", () -> {
                    int gb;
                    try { gb = Integer.parseInt(e.getText().toString().trim()); }
                    catch (NumberFormatException ex) { toast("Enter a whole number of gigabytes"); return; }
                    if (gb <= 0) { toast("Enter a positive number"); return; }
                    task("resize userdata", () -> resizeUserdata(name, gb));
                }, "Cancel");
    }

    private static String clean(String n) {
        return Names.clean(n);
    }

    // ------------------------------------------------------------------ drop-down field

    /** A tap-to-choose field (replaces the platform Spinner): label, current value, chevron; a list dialog on tap. */
    private final class Picker {
        final LinearLayout view;
        private final TextView value;
        private final String title;
        private List<String> items = new ArrayList<>();
        private int idx = -1;
        private final Runnable onPick;

        Picker(String label, Runnable onPick) {
            this.title = label;
            this.onPick = onPick;
            view = new LinearLayout(MainActivity.this);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setBackground(m.outlined(0, m.outline, 18, 1));
            view.setPadding(m.dp(18), m.dp(12), m.dp(14), m.dp(12));
            view.setClickable(true);
            view.setContentDescription(label);
            LinearLayout col = vertical();
            col.addView(m.text(label, 12, m.onSurfaceVariant, 600));
            value = m.text("", 17, m.onSurface, 650);
            col.addView(value, lp(-2, -2, 3));
            view.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            view.addView(Widgets.iconView(m, Icon.CHEVRON, m.onSurfaceVariant, 24));
            view.setOnClickListener(v -> show());
            show(0);
        }

        String get() { return idx >= 0 && idx < items.size() ? items.get(idx) : ""; }

        void set(List<String> list, String preferred) {
            String keep = get();
            items = new ArrayList<>(list);
            if (preferred != null && items.contains(preferred)) idx = items.indexOf(preferred);
            else if (items.contains(keep)) idx = items.indexOf(keep);
            else idx = items.isEmpty() ? -1 : 0;
            show(0);
        }

        void select(String name) {
            idx = items.indexOf(name);
            show(0);
        }

        private void show(int unused) {
            String g = get();
            setText(value, g.isEmpty() ? "None yet" : g);
            value.setTextColor(g.isEmpty() ? m.onSurfaceVariant : m.onSurface);
        }

        void show() {
            if (items.isEmpty()) { toast("Nothing here yet"); return; }
            LinearLayout list = vertical();
            final Dialog[] dlg = new Dialog[1];
            for (int i = 0; i < items.size(); i++) {
                final int at = i;
                boolean on = i == idx;
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
                if (on) row.setBackground(m.shape(m.secondaryContainer, 20));
                TextView t = m.text(items.get(i), 16, on ? m.onSecondaryContainer : m.onSurface, on ? 700 : 500);
                row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                if (on) row.addView(Widgets.iconView(m, Icon.CHECK, m.onSecondaryContainer, 22));
                row.setOnClickListener(v -> {
                    idx = at;
                    show(0);
                    if (dlg[0] != null) dlg[0].dismiss();
                    if (onPick != null) onPick.run();
                });
                list.addView(row, lp(-1, -2, i == 0 ? 0 : 4));
            }
            ScrollView sv = new ScrollView(MainActivity.this);
            sv.addView(list);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            FrameLayout holder = new FrameLayout(MainActivity.this);
            holder.addView(sv, new FrameLayout.LayoutParams(-1, -2));
            dlg[0] = dialog(title, null, holder, null, null, "Close");
        }
    }

    // ------------------------------------------------------------------ UI skeleton

    private void buildUi() {
        Window w = getWindow();
        w.setStatusBarColor(m.surface);
        w.setNavigationBarColor(m.container);
        int f = w.getDecorView().getSystemUiVisibility();
        if (!m.dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else f &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.getDecorView().setSystemUiVisibility(f);

        LinearLayout root = vertical();
        root.setBackgroundColor(m.surface);
        root.setLayoutDirection(L.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        FrameLayout pages = new FrameLayout(this);
        View[] built = {buildBootPage(), buildLibraryPage(), buildCatalogPage(), buildFixesPage(), buildSettingsPage()};
        for (int i = 0; i < PAGES; i++) {
            scrolls[i] = new ScrollView(this);
            scrolls[i].setVerticalScrollBarEnabled(false);
            scrolls[i].setFillViewport(false);
            scrolls[i].addView(built[i]);
            scrolls[i].setVisibility(View.GONE);
            pages.addView(scrolls[i], new FrameLayout.LayoutParams(-1, -1));
        }
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));

        nav = new Widgets.NavBar(m, new String[] {"Boot", "Library", "Catalog", "Fixes", "Settings"},
            new int[] {Icon.POWER, Icon.LAYERS, Icon.CATALOG, Icon.TUNE, Icon.SETTINGS}, i -> showPage(i, true));
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        showPage(prefs.getInt("page", 0), false);
    }

    private void showPage(int i, boolean animate) {
        if (i == page) return;
        if (page >= 0 && scrolls[page] != null) scrollPos[page] = scrolls[page].getScrollY();
        final int target = i;
        int old = page;
        page = i;
        prefs.edit().putInt("page", i).apply();
        nav.select(i, false);
        for (int k = 0; k < PAGES; k++) {
            ScrollView s = scrolls[k];
            s.animate().cancel();
            if (k == i) {
                s.setVisibility(View.VISIBLE);
                s.post(() -> s.scrollTo(0, scrollPos[target]));
                if (animate && old >= 0) {
                    s.setAlpha(0f);
                    s.setTranslationX(m.dp(i > old ? 28 : -28));
                    s.animate().alpha(1f).translationX(0).setDuration(260)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                } else {
                    s.setAlpha(1f);
                    s.setTranslationX(0);
                }
            } else if (k == old && animate) {
                s.animate().alpha(0f).setDuration(120).withEndAction(() -> { if (page != scrollsIndex(s)) s.setVisibility(View.GONE); }).start();
            } else {
                s.setVisibility(View.GONE);
            }
        }
    }

    private int scrollsIndex(ScrollView s) {
        for (int k = 0; k < PAGES; k++) if (scrolls[k] == s) return k;
        return -1;
    }

    // ------------------------------------------------------------------ page 1: Boot

    private View buildBootPage() {
        LinearLayout c = pageBox();
        header(c, "GSIBOOT", "Boot", "Run another Android beside your host, with nothing flashed.");

        // Status hero
        FrameLayout hero = new FrameLayout(this);
        heroBg = m.shape(m.primaryContainer, 40);
        hero.setBackground(heroBg);
        hero.setClipToOutline(true);
        cookie = new Widgets.Cookie(this, M3.alpha(m.primary, 0.14f), 10, 0.09f);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(m.dp(190), m.dp(190), Gravity.TOP | Gravity.END);
        cp.topMargin = -m.dp(46);
        cp.rightMargin = -m.dp(46);
        if (m.miuix) cookie.setVisibility(View.INVISIBLE);
        hero.addView(cookie, cp);

        LinearLayout hc = vertical();
        hc.setPadding(m.dp(26), m.dp(26), m.dp(26), m.dp(24));
        heroChip = m.text("STATUS", 11, m.onPrimaryContainer, 800);
        heroChip.setLetterSpacing(0.14f);
        heroChip.setPadding(m.dp(12), m.dp(6), m.dp(12), m.dp(6));
        heroChip.setBackground(m.shape(M3.alpha(m.onPrimaryContainer, 0.12f), 14));
        hc.addView(heroChip, new LinearLayout.LayoutParams(-2, -2));
        heroTitle = m.text("Checking…", 34, m.onPrimaryContainer, 800);
        hc.addView(heroTitle, lp(-2, -2, 16));
        heroSub = m.text("", 15, m.onPrimaryContainer, 450);
        hc.addView(heroSub, lp(-1, -2, 6));
        heroTexts.add(heroTitle);
        heroTexts.add(heroSub);
        heroTexts.add(heroChip);

        LinearLayout grid = vertical();
        String[][] keys = {{"root", "Root"}, {"selinux", "SELinux"}, {"image", "System image"}, {"udata", "Userdata"},
            {"fixes", "Fixes"}, {"overlays", "File overlays"}};
        for (String[] k : keys) {
            LinearLayout row = new LinearLayout(this);
            TextView l = m.text(k[1], 14, m.onPrimaryContainer, 500);
            TextView v = m.text("-", 14, m.onPrimaryContainer, 700);
            v.setGravity(Gravity.END);
            row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(v, new LinearLayout.LayoutParams(0, -2, 1.6f));
            grid.addView(row, lp(-1, -2, 9));
            heroLabels.add(l);
            heroTexts.add(v);
            stats.put(k[0], v);
        }
        hc.addView(grid, lp(-1, -2, 20));
        hero.addView(hc, new FrameLayout.LayoutParams(-1, -2));
        c.addView(hero, lp(-1, -2, 22));

        wavy = new Widgets.Wavy(m);
        wavy.setVisibility(View.GONE);
        c.addView(wavy, lp(-1, -2, 12));

        bootBtn = btn("Boot guest", Widgets.FILLED, new Icon(Icon.POWER, 0), v -> doPrebootCheck());
        bootBtn.setTextSize(18);
        c.addView(bootBtn, lp(-1, m.dp(72), 14));

        tempBtn = btn("Get temporary root", Widgets.TONAL, null, v -> confirm(
            "Runs the bundled LSPrivilege exploit (CVE-2026-43499) to give GsiBoot temporary root. "
                + "It only works on kernels with a bundled profile, lasts until reboot, and leaves SELinux "
                + "permissive. No other app gets root and no KernelSU/APatch manager is installed.",
            () -> task("temp root", () -> {
                if (TempRoot.grant(this, this::log)) Busybox.ensure(this, this::log);
                else log("temporary root was not obtained");
            })));
        c.addView(tempBtn, lp(-1, m.dp(56), 12));
        c.addView(m.body("Temporary root uses the LSPrivilege kernel exploit; it only fits supported kernels "
            + "and is cleared by a reboot."), lp(-1, -2, 8));

        LinearLayout two = new LinearLayout(this);
        returnBtn = btn("Return to host", Widgets.TONAL, new Icon(Icon.HOME, 0), v -> task("return", this::doReturn));
        setupBtn = btn("Test root", Widgets.OUTLINE, null, v -> task("setup", this::doSetup));
        two.addView(returnBtn, new LinearLayout.LayoutParams(0, m.dp(56), 1.4f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, m.dp(56), 1f);
        sp.leftMargin = m.dp(10);
        two.addView(setupBtn, sp);
        c.addView(two, lp(-1, -2, 10));

        // Options
        c.addView(section("Options"), lp(-2, -2, 30));
        LinearLayout opt = card(m.containerLow, 28, 20);
        shareMedia = new M3Switch(m);
        shareMedia.setChecked(prefs.getBoolean("shareMedia", false));
        shareMedia.setListener((s, on) -> saveSettings());
        opt.addView(switchRow("Share photos and files", "Lets the guest see the host's /data/media", shareMedia));
        permissive = new M3Switch(m);
        permissive.setChecked(prefs.getBoolean("permissive", true));
        permissive.setListener((s, on) -> saveSettings());
        opt.addView(switchRow("SELinux permissive", "On: permissive for the whole session. Off: rootd takes "
                + "u:r:kernel:s0 and SELinux switches to enforcing after it starts. Enforcing can block guest apps; "
                + "if the guest does not boot, return to the host and turn it back on.", permissive), lp(-1, -2, 18));
        opt.addView(m.body("Return gesture: hold Power + Volume Down for 5 seconds. The guest also returns "
                + "automatically on low battery, overheating, or if its zygote dies."), lp(-1, -2, 12));
        LinearLayout to = new LinearLayout(this);
        to.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tc = vertical();
        tc.addView(m.text("Safety timeout", 16, m.onSurface, 600));
        tc.addView(m.body("Back to the host if the guest is not up after (seconds)"), lp(-2, -2, 2));
        to.addView(tc, new LinearLayout.LayoutParams(0, -2, 1));
        timeoutSec = field(String.valueOf(prefs.getInt("timeout", 300)), InputType.TYPE_CLASS_NUMBER, 84);
        timeoutSec.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.leftMargin = m.dp(16);
        to.addView(timeoutSec, tp);
        opt.addView(to, lp(-1, -2, 18));
        c.addView(opt, lp(-1, -2, 12));

        // Boot profiles: the whole guest configuration, not just a fix set.
        c.addView(section("Boot profiles"), lp(-2, -2, 26));
        LinearLayout bp = card(m.containerLow, 28, 18);
        bp.addView(m.body("Save the image, userdata, fixes and options together. Loading a profile "
                + "switches the whole guest in one tap."));
        bootProfilePick = new Picker("Saved boot profile", null);
        reloadBootProfiles();
        bp.addView(bootProfilePick.view, lp(-1, -2, 14));
        bootProfileStatus = m.body("");
        bootProfileStatus.setTextSize(12);
        bp.addView(bootProfileStatus, lp(-1, -2, 8));
        Widgets.Flow bpRow = new Widgets.Flow(this, m.dp(8));
        bpRow.addView(btn("Load", Widgets.TONAL, null, v -> loadBootProfile()), new ViewGroupLP(m.dp(46)));
        bpRow.addView(btn("Save current…", Widgets.TEXT, new Icon(Icon.PLUS, 0), v -> ask("Boot profile name", bootProfilePick.get(), n -> {
            BootProfiles.save(this, snapshotProfile(n));
            reloadBootProfiles();
            bootProfilePick.select(n);
            updateBootProfileStatus();
            toast("Boot profile saved");
        })), new ViewGroupLP(m.dp(46)));
        bpRow.addView(btn("Update", Widgets.TEXT, null, v -> {
            String n = bootProfilePick.get();
            if (n.isEmpty()) { toast("Save a profile first"); return; }
            BootProfiles.save(this, snapshotProfile(n));
            reloadBootProfiles();
            bootProfilePick.select(n);
            updateBootProfileStatus();
            toast("Profile updated");
        }), new ViewGroupLP(m.dp(46)));
        bpRow.addView(btn("Delete", Widgets.DANGER, null, v -> {
            String n = bootProfilePick.get();
            if (n.isEmpty()) return;
            confirm(L.f("Delete the boot profile \"%s\"? Images and userdata are kept.", n), () -> {
                BootProfiles.remove(this, n);
                reloadBootProfiles();
                updateBootProfileStatus();
            });
        }), new ViewGroupLP(m.dp(46)));
        bp.addView(bpRow, lp(-1, -2, 14));
        bp.addView(m.body("The last boot is saved automatically as \"Last boot\". A successful boot "
                + "is marked when the guest reaches its home screen."), lp(-1, -2, 8));
        c.addView(bp, lp(-1, -2, 10));

        // Boot diagnostics and history
        c.addView(section("Boot history"), lp(-2, -2, 26));
        LinearLayout bd = card(m.containerLow, 28, 18);
        bootResultView = m.body("No boot result yet");
        bootResultView.setTextSize(13);
        bd.addView(bootResultView);
        Widgets.Flow bdRow = new Widgets.Flow(this, m.dp(8));
        bdRow.addView(btn("Refresh", Widgets.TONAL, null, v -> loadBootDiag()), new ViewGroupLP(m.dp(46)));
        bdRow.addView(btn("Boot logs", Widgets.TEXT, null, v -> task("logs", () -> {
            for (String f : new String[] {"boot_result.env", "boot_history.txt"}) {
                log("--- " + f);
                log(Root.run("cat " + S + "/" + f + " 2>/dev/null"));
            }
        })), new ViewGroupLP(m.dp(46)));
        bd.addView(bdRow, lp(-1, -2, 12));
        bd.addView(m.body("Recent attempts"), lp(-1, -2, 10));
        bootHistoryView = m.body("");
        bootHistoryView.setTextSize(12);
        bd.addView(bootHistoryView, lp(-1, -2, 4));
        c.addView(bd, lp(-1, -2, 10));

        // Guest slots: named image + userdata setups with snapshots
        c.addView(section("Guest slots"), lp(-2, -2, 26));
        LinearLayout sl = card(m.containerLow, 28, 18);
        sl.addView(m.body("A slot pairs a system image with its own userdata and optional snapshot. "
                + "Activating a slot switches the whole guest setup."));
        slotPick = new Picker("Guest slot", () -> {
            String name = slotPick == null ? "" : slotPick.get();
            prefs.edit().putString("slotSelected", name).apply();
        });
        sl.addView(slotPick.view, lp(-1, -2, 12));
        slotsBox = vertical();
        sl.addView(slotsBox, lp(-1, -2, 6));
        slotsUsageView = m.body("");
        slotsUsageView.setTextSize(12);
        sl.addView(slotsUsageView, lp(-1, -2, 6));
        Widgets.Flow sf = new Widgets.Flow(this, m.dp(8));
        sf.addView(btn("Create slot", Widgets.TONAL, new Icon(Icon.PLUS, 0), v -> ask("New slot name", "slot" + (slotCount() + 1),
                n -> task("create slot", () -> createSlot(n)))), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Activate slot", Widgets.TONAL, null, v -> task("activate slot", () -> activateSlot(selectedSlotName()))),
                new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Snapshot", Widgets.TEXT, null, v -> task("slot snapshot", () -> snapshotSlot(selectedSlotName()))),
                new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Rollback", Widgets.TEXT, null, v -> confirm("Restore the snapshot over this slot's userdata?",
                () -> task("slot rollback", () -> rollbackSlot(selectedSlotName())))), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Clone…", Widgets.TEXT, null, v -> ask("Name for the cloned slot", selectedSlotName() + "-copy",
                n -> task("clone slot", () -> cloneSlot(selectedSlotName(), n)))), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Reset", Widgets.DANGER, null, v -> confirm("Erase this slot's userdata and snapshot?",
                () -> task("reset slot", () -> resetSlot(selectedSlotName())))), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Delete", Widgets.DANGER, null, v -> confirm("Delete this slot, its userdata and its snapshot?",
                () -> task("delete slot", () -> deleteSlot(selectedSlotName())))), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Export slot…", Widgets.TEXT, null, v -> beginSlotExport()), new ViewGroupLP(m.dp(46)));
        sf.addView(btn("Import slot…", Widgets.TEXT, null, v -> pick(PICK_SLOT_IMPORT)), new ViewGroupLP(m.dp(46)));
        sl.addView(sf, lp(-1, -2, 10));
        autoSnapshot = new M3Switch(m);
        autoSnapshot.setChecked(prefs.getBoolean("autoSnapshot", false));
        autoSnapshot.setListener((sw, on) -> prefs.edit().putBoolean("autoSnapshot", on).apply());
        sl.addView(switchRow("Auto-snapshot before boot", "Save a snapshot of the active slot before booting", autoSnapshot),
                lp(-1, -2, 10));
        c.addView(sl, lp(-1, -2, 10));

        // Host apps: stage host APKs so the guest installs them on first boot
        c.addView(section("Host apps"), lp(-2, -2, 26));
        LinearLayout ha = card(m.containerLow, 28, 18);
        ha.addView(m.body("Pick installed host apps to copy into the guest at boot. Their APKs are staged "
                + "on the host and installed by the guest package manager once it starts."));
        hostAppsStatus = m.body("No apps staged");
        hostAppsStatus.setTextSize(13);
        ha.addView(hostAppsStatus, lp(-1, -2, 10));
        Widgets.Flow haRow = new Widgets.Flow(this, m.dp(8));
        haRow.addView(btn("Choose apps…", Widgets.TONAL, new Icon(Icon.PLUS, 0), v -> showHostAppsChooser()),
                new ViewGroupLP(m.dp(46)));
        haRow.addView(btn("Refresh", Widgets.TEXT, null, v -> refreshHostApps()), new ViewGroupLP(m.dp(46)));
        haRow.addView(btn("Clear staged", Widgets.DANGER, null, v -> confirm("Remove all staged host apps?",
                () -> task("clear host apps", () -> { clearHostApps(); }))), new ViewGroupLP(m.dp(46)));
        ha.addView(haRow, lp(-1, -2, 12));
        c.addView(ha, lp(-1, -2, 10));

        // Activity log
        c.addView(section("Activity"), lp(-2, -2, 26));
        Widgets.Flow logActions = new Widgets.Flow(this, m.dp(8));
        logActions.addView(btn("Boot logs", Widgets.TEXT, null, v -> task("logs", () -> {
            for (String f : new String[] {"switch.log", "takeover.log", "sf.log", "derive_classpath.log", "zygote_stderr.log", "guard.log"}) {
                log("--- " + f);
                log(Root.run("tail -n 40 " + S + "/" + f + " 2>&1"));
            }
        })), new ViewGroupLP(m.dp(40)));
        logActions.addView(btn("Copy", Widgets.TEXT, null, v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("GsiBoot log", logView.getText()));
            toast("Log copied");
        }), new ViewGroupLP(m.dp(40)));
        logActions.addView(btn("Share", Widgets.TEXT, null, v -> shareLog()), new ViewGroupLP(m.dp(40)));
        logActions.addView(btn("Diagnostics", Widgets.TEXT, null, v -> exportDiagnostics()), new ViewGroupLP(m.dp(40)));
        logActions.addView(btn("Clear", Widgets.TEXT, null, v -> { setText(logView, ""); history.setLength(0); }), new ViewGroupLP(m.dp(40)));
        c.addView(logActions, lp(-1, -2, 6));

        logView = new TextView(this);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setTextSize(11.5f);
        logView.setTextColor(m.onSurface);
        logView.setTextIsSelectable(true);
        logView.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
        logView.setContentDescription("Activity log");
        setText(logView, "");
        logScroll = new ScrollView(this);
        logScroll.setBackground(m.shape(m.containerLow, 24));
        logScroll.addView(logView);
        c.addView(logScroll, lp(-1, m.dp(240), 10));
        return c;
    }


    // ------------------------------------------------------------------ boot diagnostics, slots, host apps

    private void loadBootDiag() {
        new Thread(() -> {
            String env = Root.run("cat " + S + "/boot_result.env 2>/dev/null");
            String hist = Root.run("cat " + S + "/boot_history.txt 2>/dev/null");
            final String summary = bootResultSummary(BootDiag.parse(env));
            final String history = bootHistorySummary(hist);
            runOnUiThread(() -> {
                setText(bootResultView, summary);
                setText(bootHistoryView, history);
            });
        }).start();
    }

    private static String bootResultSummary(BootDiag.Result r) {
        if (!r.present()) return L.t("No boot result yet");
        StringBuilder sb = new StringBuilder();
        String title;
        if (r.success()) title = L.t("Boot succeeded");
        else if ("returned".equalsIgnoreCase(r.result)) title = L.t("Guest returned to host");
        else title = L.t("Boot failed");
        sb.append(title);
        if (!r.reason.isEmpty()) sb.append(" · ").append(L.t(BootDiag.title(r.reason)));
        if (!r.detail.isEmpty()) sb.append("\n").append(L.t(r.detail));
        String adv = BootDiag.advice(r.reason);
        if (!r.success() && !adv.isEmpty()) sb.append("\n").append(L.t(adv));
        if (!r.profile.isEmpty()) sb.append("\n").append(L.t("Profile")).append(": ").append(r.profile);
        if (r.time > 0) sb.append("\n").append(android.text.format.DateFormat
                .format("MMM d, HH:mm", r.time * 1000L));
        return sb.toString();
    }

    private static String bootHistorySummary(String text) {
        List<String> lines = BootDiag.history(text);
        if (lines.isEmpty()) return L.t("No boot history yet");
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, lines.size() - 8);
        for (int i = lines.size() - 1; i >= start; i--) {
            BootDiag.Result r = BootDiag.parseHistoryLine(lines.get(i));
            if (!r.present()) continue;
            if (sb.length() > 0) sb.append('\n');
            if (r.time > 0) sb.append(android.text.format.DateFormat
                    .format("MMM d, HH:mm", r.time * 1000L)).append(" · ");
            if (r.success()) sb.append(L.t("Boot succeeded"));
            else if ("returned".equalsIgnoreCase(r.result)) sb.append(L.t("Guest returned to host"));
            else sb.append(L.t("Boot failed"));
            if (!r.reason.isEmpty()) sb.append(" (").append(L.t(BootDiag.title(r.reason))).append(")");
            if (!r.profile.isEmpty()) sb.append(" · ").append(r.profile);
        }
        return sb.toString();
    }

    private List<GuestSlots.Slot> slotsList() {
        return GuestSlots.decode(prefs.getString(GuestSlots.KEY, "[]"));
    }

    private void saveSlots(List<GuestSlots.Slot> slots) {
        prefs.edit().putString(GuestSlots.KEY, GuestSlots.encode(slots)).apply();
    }

    private int slotCount() { return slotsList().size(); }

    private String selectedSlotName() {
        if (slotPick == null) return "";
        return slotPick.get();
    }

    private GuestSlots.Slot selectedSlot() {
        List<GuestSlots.Slot> list = slotsList();
        String name = selectedSlotName();
        if (name.isEmpty() && !list.isEmpty()) {
            name = list.get(0).name;
            prefs.edit().putString("slotSelected", name).apply();
        }
        return GuestSlots.find(list, name);
    }

    private void reloadSlots() {
        final List<GuestSlots.Slot> slots = slotsList();
        List<String> names = new ArrayList<>();
        for (GuestSlots.Slot slot : slots) names.add(slot.name);
        if (slotPick != null) {
            String sel = prefs.getString("slotSelected", "");
            if (!names.contains(sel)) sel = names.isEmpty() ? "" : names.get(0);
            slotPick.set(names, sel);
            prefs.edit().putString("slotSelected", slotPick.get()).apply();
        }
        if (slotsBox == null) return;
        renderSlotRows(slots, null);
        new Thread(() -> {
            List<Long> usage = new ArrayList<>();
            long totalKb = 0;
            for (GuestSlots.Slot slot : slots) {
                long kb = 0;
                if (slot.udata != null && !slot.udata.isEmpty()) {
                    String v = Root.run("du -sk '" + S + "/userdata/" + slot.udata + ".img' 2>/dev/null | awk '{print $1}'").trim();
                    try { kb = Long.parseLong(v); } catch (Exception ignored) {}
                }
                usage.add(kb);
                totalKb += kb;
            }
            final List<Long> found = usage;
            final String line = L.t("Slot usage") + ": " + Names.humanBytes(totalKb * 1024L)
                    + " · " + slots.size() + (slots.size() == 1 ? " " + L.t("slot") : " " + L.t("slots"));
            runOnUiThread(() -> {
                renderSlotRows(slots, found);
                setText(slotsUsageView, line);
            });
        }).start();
    }

    private void renderSlotRows(List<GuestSlots.Slot> slots, List<Long> usage) {
        if (slotsBox == null) return;
        slotsBox.removeAllViews();
        if (slots.isEmpty()) {
            slotsBox.addView(m.body("No guest slots yet"));
            return;
        }
        for (int i = 0; i < slots.size(); i++) {
            GuestSlots.Slot slot = slots.get(i);
            long kb = usage != null && i < usage.size() ? usage.get(i) : 0;
            LinearLayout row = vertical();
            row.setPadding(0, m.dp(8), 0, m.dp(8));
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = m.text(slot.name, 15, m.onSurface, 650);
            top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            if (slot.hasSnapshot()) {
                TextView badge = m.text("Snapshot saved", 11, m.onPrimaryContainer, 700);
                badge.setPadding(m.dp(8), m.dp(4), m.dp(8), m.dp(4));
                badge.setBackground(m.shape(m.primaryContainer, 10));
                top.addView(badge);
            }
            row.addView(top);
            TextView summary = m.body(GuestSlots.summary(slot, kb));
            summary.setTextSize(12);
            row.addView(summary, lp(-1, -2, 2));
            slotsBox.addView(row);
        }
    }

    private void createSlot(String name) throws Exception {
        String slotName = GuestSlots.safeName(name);
        if (slotName.isEmpty()) { log("slot name is empty"); return; }
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        if (GuestSlots.find(list, slotName) != null) { log("a slot named '" + slotName + "' already exists"); return; }
        String image = imagePick == null ? prefs.getString("image", "") : imagePick.get();
        if (image.isEmpty()) { log("select a system image first"); return; }
        if (!Root.run("[ -f '" + S + "/images/" + image + ".raw' ] && echo yes").contains("yes")) {
            log("image not found: " + image);
            return;
        }
        String ud = GuestSlots.udataName(slotName);
        if (!Root.run("[ -f '" + S + "/userdata/" + ud + ".img' ] && echo yes").contains("yes")) {
            doUserdata(ud);
            if (!Root.run("[ -f '" + S + "/userdata/" + ud + ".img' ] && echo yes").contains("yes")) {
                log("could not create slot userdata");
                return;
            }
        }
        long now = System.currentTimeMillis() / 1000L;
        GuestSlots.Slot slot = new GuestSlots.Slot();
        slot.name = slotName;
        slot.image = image;
        slot.udata = ud;
        slot.created = now;
        slot.lastUsed = now;
        GuestSlots.upsert(list, slot);
        saveSlots(list);
        prefs.edit().putString("slotSelected", slotName).apply();
        log("created slot '" + slotName + "' (" + image + " · " + ud + ")");
        runOnUiThread(() -> { reloadSlots();
            if (slotPick != null) slotPick.select(slotName); });
    }

    private void activateSlot(String name) throws Exception {
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot slot = GuestSlots.find(list, name);
        if (slot == null) { log("no slot selected"); return; }
        if (slot.image.isEmpty() || !Root.run("[ -f '" + S + "/images/" + slot.image + ".raw' ] && echo yes").contains("yes")) {
            log("slot image is missing: " + slot.image);
            return;
        }
        if (!slot.udata.isEmpty() && !Root.run("[ -f '" + S + "/userdata/" + slot.udata + ".img' ] && echo yes").contains("yes")) {
            log("slot userdata is missing: " + slot.udata);
            return;
        }
        slot.lastUsed = System.currentTimeMillis() / 1000L;
        saveSlots(list);
        prefs.edit().putString("image", slot.image).putString("udata", slot.udata)
                .putString("slotSelected", slot.name).apply();
        log("activated slot '" + slot.name + "': " + slot.image + " · " + slot.udata);
        runOnUiThread(() -> { reloadSlots();
            if (imagePick != null) imagePick.select(slot.image);
            if (udPick != null && !slot.udata.isEmpty()) udPick.select(slot.udata); });
    }

    private void snapshotSlot(String name) throws Exception {
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot slot = GuestSlots.find(list, name);
        if (slot == null) { log("no slot selected"); return; }
        if (slot.udata.isEmpty() || !Root.run("[ -f '" + S + "/userdata/" + slot.udata + ".img' ] && echo yes").contains("yes")) {
            log("slot userdata is missing: " + slot.udata);
            return;
        }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot snapshot slot"); return; }
        String dir = GuestSlots.dir(S, slot.name);
        String snap = GuestSlots.snapshotPath(S, slot.name);
        Root.run("mkdir -p '" + dir + "'");
        String out = Root.run("cd '" + S + "/userdata' && " + busyboxCmd() + " tar -czf '" + snap + "' '" + slot.udata + ".img' 2>&1");
        if (!out.isEmpty()) log(out);
        if (!Root.run("[ -s '" + snap + "' ] && echo yes").contains("yes")) { log("snapshot failed"); return; }
        slot.snapshot = System.currentTimeMillis() / 1000L;
        saveSlots(list);
        log("snapshot saved for slot '" + slot.name + "' (" + Root.run("stat -c %s '" + snap + "'").trim() + " bytes)");
        runOnUiThread(this::reloadSlots);
    }

    private void rollbackSlot(String name) throws Exception {
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot slot = GuestSlots.find(list, name);
        if (slot == null) { log("no slot selected"); return; }
        String snap = GuestSlots.snapshotPath(S, slot.name);
        if (!Root.run("[ -s '" + snap + "' ] && echo yes").contains("yes")) { log("this slot has no snapshot"); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot roll back slot"); return; }
        String first = Root.run(busyboxCmd() + " tar -tzf '" + snap + "' 2>/dev/null | head -n 1").trim();
        String entry = Storage.backupImageEntry(first);
        if (entry.isEmpty()) { log("snapshot does not contain a userdata image: " + first); return; }
        if (slot.udata.isEmpty()) {
            slot.udata = GuestSlots.udataName(slot.name);
            saveSlots(list);
        }
        String tmp = S + "/userdata/.rollback-" + slot.name;
        String restore = "rm -rf '" + tmp + "' && mkdir -p '" + tmp + "' && "
                + busyboxCmd() + " tar -xzf '" + snap + "' -C '" + tmp + "' 2>/dev/null && "
                + "[ -f '" + tmp + "/" + entry + "' ] && "
                + "mv -f '" + tmp + "/" + entry + "' '" + S + "/userdata/" + slot.udata + ".img' "
                + "&& echo restored";
        String restored = Root.run(restore);
        Root.run("rm -rf '" + tmp + "'");
        if (!restored.contains("restored")) {
            log("rollback failed; snapshot kept");
            return;
        }
        log("snapshot restored for slot '" + slot.name + "'");
        runOnUiThread(this::reloadSlots);
    }

    private void cloneSlot(String from, String to) throws Exception {
        String target = GuestSlots.safeName(to);
        if (target.isEmpty()) { log("slot name is empty"); return; }
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot src = GuestSlots.find(list, from);
        if (src == null) { log("no slot selected"); return; }
        if (GuestSlots.find(list, target) != null) { log("a slot named '" + target + "' already exists"); return; }
        GuestSlots.Slot copy = src.copy();
        copy.name = target;
        copy.created = System.currentTimeMillis() / 1000L;
        copy.lastUsed = 0;
        copy.snapshot = 0;
        String newUd = GuestSlots.udataName(target);
        if (!src.udata.isEmpty() && Root.run("[ -f '" + S + "/userdata/" + src.udata + ".img' ] && echo yes").contains("yes")) {
            Root.run("cp -f '" + S + "/userdata/" + src.udata + ".img' '" + S + "/userdata/" + newUd + ".img'");
            copy.udata = newUd;
            String srcSnap = GuestSlots.snapshotPath(S, src.name);
            if (Root.run("[ -s '" + srcSnap + "' ] && echo yes").contains("yes")) {
                String dstDir = GuestSlots.dir(S, target);
                Root.run("mkdir -p '" + dstDir + "' && cp -f '" + srcSnap + "' '" + dstDir + "/snapshot.tgz'");
                copy.snapshot = src.snapshot > 0 ? src.snapshot : System.currentTimeMillis() / 1000L;
            }
        }
        GuestSlots.upsert(list, copy);
        saveSlots(list);
        prefs.edit().putString("slotSelected", target).apply();
        log("cloned slot '" + src.name + "' to '" + target + "'");
        runOnUiThread(() -> { reloadSlots();
            if (slotPick != null) slotPick.select(target); });
    }

    private void resetSlot(String name) throws Exception {
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot slot = GuestSlots.find(list, name);
        if (slot == null) { log("no slot selected"); return; }
        String ud = slot.udata.isEmpty() ? GuestSlots.udataName(slot.name) : slot.udata;
        Root.run("rm -f '" + S + "/userdata/" + ud + ".img'; rm -rf '" + GuestSlots.dir(S, slot.name) + "'");
        doUserdata(ud);
        slot.udata = ud;
        slot.snapshot = 0;
        saveSlots(list);
        log("slot '" + slot.name + "' reset");
        runOnUiThread(this::reloadSlots);
    }

    private void deleteSlot(String name) throws Exception {
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        GuestSlots.Slot slot = GuestSlots.find(list, name);
        if (slot == null) { log("no slot selected"); return; }
        if (!slot.udata.isEmpty()) deleteUserdataFile(slot.udata);
        Root.run("rm -rf '" + GuestSlots.dir(S, slot.name) + "'");
        GuestSlots.remove(list, slot.name);
        saveSlots(list);
        if (selectedSlotName().equals(slot.name)) prefs.edit().remove("slotSelected").apply();
        log("deleted slot '" + slot.name + "'");
        runOnUiThread(this::reloadSlots);
    }

    private String shq(String s) {
        return "'" + (s == null ? "" : s.replace("'", "'\\''")) + "'";
    }

    private void beginSlotExport() {
        String name = selectedSlotName();
        if (name.isEmpty()) { toast("No slot selected"); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "gsiboot-slot-" + GuestSlots.safeName(name) + ".zip");
        slotExportName = name;
        startActivityForResult(i, PICK_SLOT_EXPORT);
    }

    private void exportSlot(Uri uri, String name) throws Exception {
        GuestSlots.Slot slot = GuestSlots.find(slotsList(), name);
        if (slot == null) throw new IOException("slot not found");
        String udPath = S + "/userdata/" + slot.udata + ".img";
        boolean hasUd = !slot.udata.isEmpty() && Root.run("[ -f '" + udPath + "' ] && echo yes").contains("yes");
        GuestSlots.Slot meta = slot.copy();
        if (hasUd) meta.udata = slot.udata;
        try (OutputStream raw = getContentResolver().openOutputStream(uri, "w")) {
            if (raw == null) throw new IOException("cannot open destination");
            try (ZipOutputStream zip = new ZipOutputStream(raw)) {
                zip.putNextEntry(new ZipEntry("slot.json"));
                zip.write(GuestSlots.encode(java.util.Collections.singletonList(meta)).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                if (hasUd) {
                    zip.putNextEntry(new ZipEntry("userdata.img"));
                    Process p = Root.open("cat " + shq(udPath));
                    try (InputStream in = p.getInputStream()) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) > 0) zip.write(buf, 0, n);
                    }
                    p.waitFor();
                    zip.closeEntry();
                }
            }
        }
    }

    private void importSlot(Uri uri, String requestedName) throws Exception {
        String target = GuestSlots.safeName(requestedName);
        if (target.isEmpty()) { log("slot name is empty"); return; }
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        List<GuestSlots.Slot> list = slotsList();
        if (GuestSlots.find(list, target) != null) { log("a slot named '" + target + "' already exists"); return; }
        GuestSlots.Slot meta = null;
        boolean hasUd = false;
        try (InputStream raw = getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("cannot read the selected slot file");
            BufferedInputStream in = new BufferedInputStream(raw, 1 << 16);
            in.mark(4);
            byte[] magic = new byte[4];
            int mn = in.read(magic);
            in.reset();
            boolean isZip = mn == 4 && magic[0] == 'P' && magic[1] == 'K';
            if (isZip) {
                ZipInputStream zip = new ZipInputStream(in);
                ZipEntry e;
                String ud = GuestSlots.udataName(target);
                while ((e = zip.getNextEntry()) != null) {
                    if ("slot.json".equals(e.getName())) {
                        java.io.ByteArrayOutputStream sb = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = zip.read(buf)) > 0) sb.write(buf, 0, n);
                        List<GuestSlots.Slot> parsed = GuestSlots.decode(new String(sb.toByteArray(), StandardCharsets.UTF_8));
                        if (!parsed.isEmpty()) meta = parsed.get(0);
                    } else if ("userdata.img".equals(e.getName())) {
                        Root.run("mkdir -p " + S + "/userdata");
                        String dest = S + "/userdata/" + ud + ".img";
                        Root.run("rm -f '" + dest + "'");
                        // Root.pipeTo reads until the entry ends.
                        Root.pipeTo(zip, dest);
                        hasUd = Root.run("[ -f '" + dest + "' ] && echo yes").contains("yes");
                        if (!hasUd) throw new IOException("userdata was not extracted");
                    }
                    zip.closeEntry();
                }
            } else {
                java.io.ByteArrayOutputStream sb = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) sb.write(buf, 0, n);
                List<GuestSlots.Slot> parsed = GuestSlots.decode(new String(sb.toByteArray(), StandardCharsets.UTF_8));
                if (!parsed.isEmpty()) meta = parsed.get(0);
            }
        }
        if (meta == null && !hasUd) throw new IOException("not a valid GsiBoot slot export");
        GuestSlots.Slot slot = new GuestSlots.Slot();
        slot.name = target;
        slot.image = meta != null && meta.image != null ? meta.image : prefs.getString("image", "");
        slot.created = System.currentTimeMillis() / 1000L;
        if (hasUd) slot.udata = GuestSlots.udataName(target);
        else slot.udata = meta != null && meta.udata != null ? meta.udata : "";
        if (meta != null && meta.snapshot > 0 && !hasUd) slot.snapshot = meta.snapshot;
        GuestSlots.upsert(list, slot);
        saveSlots(list);
        prefs.edit().putString("slotSelected", target).apply();
        log("imported slot '" + target + "'" + (hasUd ? " with userdata" : ""));
        runOnUiThread(() -> { reloadSlots();
            if (slotPick != null) slotPick.select(target); });
    }

    // Host apps staging

    private void refreshHostApps() {
        new Thread(() -> {
            String text = Root.run("cat " + HostApps.LIST + " 2>/dev/null");
            List<HostApps.Staged> list = HostApps.parseList(text);
            StringBuilder sb = new StringBuilder();
            if (list.isEmpty()) {
                sb.append(L.t("No apps staged"));
            } else {
                sb.append(L.t("Staged")).append(": ").append(list.size());
                for (HostApps.Staged s : list) {
                    sb.append("\n· ").append(s.label.isEmpty() ? s.pkg : s.label)
                            .append(" (").append(s.pkg).append(", ").append(s.files).append(" APK")
                            .append(s.files == 1 ? "" : "s").append(")");
                }
            }
            final String out = sb.toString();
            runOnUiThread(() -> setText(hostAppsStatus, out));
        }).start();
    }

    private void showHostAppsChooser() {
        new Thread(() -> {
            final List<Object[]> choices = new ArrayList<>();
            final java.util.Set<String> staged = new java.util.HashSet<>();
            for (HostApps.Staged s : HostApps.parseList(Root.run("cat " + HostApps.LIST + " 2>/dev/null"))) staged.add(s.pkg);
            try {
                PackageManager pm = getPackageManager();
                List<PackageInfo> packages = new ArrayList<>(pm.getInstalledPackages(0));
                packages.sort((a, b) -> {
                    String la = "", lb = "";
                    try { la = pm.getApplicationLabel(a.applicationInfo).toString(); } catch (Exception ignored) {}
                    try { lb = pm.getApplicationLabel(b.applicationInfo).toString(); } catch (Exception ignored) {}
                    return la.compareToIgnoreCase(lb);
                });
                for (PackageInfo pi : packages) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null) continue;
                    if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                    if (getPackageName().equals(pi.packageName)) continue;
                    String label;
                    try { label = pm.getApplicationLabel(ai).toString(); } catch (Exception e) { label = pi.packageName; }
                    choices.add(new Object[] {pi.packageName, label});
                }
            } catch (Exception e) {
                log("could not list host apps: " + e);
            }
            runOnUiThread(() -> showHostAppsDialog(choices, staged));
        }).start();
    }

    private void showHostAppsDialog(List<Object[]> choices, java.util.Set<String> staged) {
        if (choices.isEmpty()) { toast("No installed user apps found"); return; }
        final Map<String, String> selected = new LinkedHashMap<>();
        for (Object[] c : choices) if (staged.contains((String) c[0])) selected.put((String) c[0], (String) c[1]);
        LinearLayout list = vertical();
        final Dialog[] dlg = new Dialog[1];
        for (final Object[] c : choices) {
            final String pkg = (String) c[0], label = (String) c[1];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, m.dp(8), 0, m.dp(8));
            LinearLayout col = vertical();
            col.addView(m.text(label, 15, m.onSurface, 600));
            col.addView(m.body(pkg), lp(-1, -2, 2));
            M3Switch sw = new M3Switch(m);
            sw.setChecked(selected.containsKey(pkg));
            sw.setListener((s, on) -> {
                if (on) selected.put(pkg, label);
                else selected.remove(pkg);
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
            sp.leftMargin = m.dp(12);
            row.addView(sw, sp);
            list.addView(row);
        }
        ScrollView sv = new ScrollView(this);
        int maxH = Math.min(getResources().getDisplayMetrics().heightPixels * 3 / 5, m.dp(460));
        sv.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, maxH));
        sv.addView(list);
        // The app list scrolls inside a fixed-height holder.
        FrameLayout holder = new FrameLayout(this);
        holder.addView(sv, new FrameLayout.LayoutParams(-1, maxH));
        LinearLayout box = vertical();
        box.addView(holder, new LinearLayout.LayoutParams(-1, maxH));
        dlg[0] = dialog("Choose host apps", null, box, "Stage apps", () -> {
            final LinkedHashMap<String, String> pick = new LinkedHashMap<>(selected);
            task("host apps", () -> stageHostApps(pick));
        }, "Cancel");
    }

    private void stageHostApps(LinkedHashMap<String, String> selected) throws Exception {
        if (!Root.available()) { log("root is required to stage host apps"); return; }
        Root.run("rm -rf " + HostApps.DIR + " " + HostApps.LIST + "; mkdir -p " + HostApps.DIR);
        StringBuilder listText = new StringBuilder();
        int staged = 0;
        PackageManager pm = getPackageManager();
        for (Map.Entry<String, String> e : selected.entrySet()) {
            String pkg = e.getKey(), label = e.getValue();
            String safe = HostApps.safePkg(pkg);
            String dir = HostApps.DIR + "/" + safe;
            Root.run("mkdir -p " + dir);
            List<String> paths = HostApps.parsePmPath(Root.run("pm path " + shq(pkg) + " 2>/dev/null"));
            if (paths.isEmpty()) {
                try {
                    PackageInfo pi = pm.getPackageInfo(pkg, 0);
                    if (pi.applicationInfo != null && pi.applicationInfo.sourceDir != null) paths.add(pi.applicationInfo.sourceDir);
                    if (pi.applicationInfo != null && pi.applicationInfo.splitSourceDirs != null) {
                        paths.addAll(Arrays.asList(pi.applicationInfo.splitSourceDirs));
                    }
                } catch (Exception ignored) {}
            }
            int copied = 0;
            java.util.Set<String> names = new java.util.HashSet<>();
            for (String src : paths) {
                String apk = HostApps.safeApkName(src);
                if (!names.add(apk)) continue;
                if (!Root.run("[ -f " + shq(src) + " ] && echo yes").contains("yes")) continue;
                Root.run("cp -f " + shq(src) + " " + shq(dir + "/" + apk));
                if (Root.run("[ -f " + shq(dir + "/" + apk) + " ] && echo yes").contains("yes")) copied++;
            }
            if (copied > 0) {
                listText.append(HostApps.listLine(pkg, label, copied)).append('\n');
                staged++;
            } else {
                Root.run("rm -rf " + shq(dir));
                log("could not stage " + pkg + " (no APK copied)");
            }
        }
        Root.pipeTo(new ByteArrayInputStream(listText.toString().getBytes(StandardCharsets.UTF_8)), HostApps.LIST);
        Root.run("chmod -R a+rX " + HostApps.DIR + "; chmod 644 " + HostApps.LIST);
        log("staged " + staged + " host app(s) for guest install");
        runOnUiThread(this::refreshHostApps);
    }

    private void clearHostApps() {
        Root.run("rm -rf " + HostApps.DIR + " " + HostApps.LIST);
        log("cleared staged host apps");
        runOnUiThread(this::refreshHostApps);
    }

    // ------------------------------------------------------------------ page 2: Library

    private View buildLibraryPage() {
        LinearLayout c = pageBox();
        header(c, "STORAGE", "Library", "System images and the private storage each guest gets.");

        c.addView(section("Storage"), lp(-2, -2, 24));
        LinearLayout st = card(m.containerLow, 28, 18);
        storageSummary = m.body("Checking free space…");
        st.addView(storageSummary);
        Widgets.Flow stRow = new Widgets.Flow(this, m.dp(8));
        stRow.addView(btn("Refresh", Widgets.TONAL, null, v -> refresh()), new ViewGroupLP(m.dp(46)));
        stRow.addView(btn("Clean temp files", Widgets.TEXT, null, v -> confirm(
            "Remove unfinished downloads, .part files and the app cache? Finished images and userdata are kept.",
            () -> task("clean temp", this::cleanTemporary))), new ViewGroupLP(m.dp(46)));
        stRow.addView(btn("Find duplicates", Widgets.TEXT, null, v -> task("find duplicates", this::findDuplicates)),
                new ViewGroupLP(m.dp(46)));
        st.addView(stRow, lp(-1, -2, 14));
        autoPrune = new M3Switch(m);
        autoPrune.setChecked(prefs.getBoolean("autoPrune", true));
        autoPrune.setListener((sw, on) -> prefs.edit().putBoolean("autoPrune", on).apply());
        st.addView(switchRow("Auto-prune old transfers", "Removes unfinished .part files older than 7 days",
                autoPrune), lp(-1, -2, 10));
        st.addView(m.body("The image store is /data/local/tmp/gsiboot. Free space is checked before "
                + "downloads, imports and new partitions."), lp(-1, -2, 8));
        c.addView(st, lp(-1, -2, 10));

        c.addView(section("System images"), lp(-2, -2, 24));
        LinearLayout img = card(m.containerLow, 28, 18);
        imagePick = new Picker("System image", () -> prefs.edit().putString("image", imagePick.get()).apply());
        img.addView(imagePick.view, new LinearLayout.LayoutParams(-1, -2));
        imageInfo = m.body("");
        imageInfo.setTextSize(12);
        img.addView(imageInfo, lp(-1, -2, 6));
        Widgets.Flow imgRow = new Widgets.Flow(this, m.dp(8));
        imgRow.addView(btn("Upload image", Widgets.TONAL, new Icon(Icon.PLUS, 0), v -> pick(PICK_SYSTEM)), new ViewGroupLP(m.dp(46)));
        imgRow.addView(btn("Verify", Widgets.TEXT, null, v ->
            task("verify image", () -> verifyImage(imagePick.get()))), new ViewGroupLP(m.dp(46)));
        imgRow.addView(btn("Rename", Widgets.TEXT, null, v -> ask("Rename image", imagePick.get(), n ->
            task("rename", () -> rename("images", imagePick.get(), ".raw", n, "image")))), new ViewGroupLP(m.dp(46)));
        imgRow.addView(btn("Delete", Widgets.DANGER, null, v -> confirm("Delete the selected system image file?", () ->
            task("delete image", () -> removeNamed("images", imagePick.get(), ".raw")))), new ViewGroupLP(m.dp(46)));
        img.addView(imgRow, lp(-1, -2, 14));
        imageManager = vertical();
        img.addView(imageManager, lp(-1, -2, 8));
        c.addView(img, lp(-1, -2, 10));

        c.addView(section("Private userdata"), lp(-2, -2, 28));
        LinearLayout ud = card(m.containerLow, 28, 18);
        ud.addView(m.body("Each guest keeps its apps, accounts and settings in its own file. Your phone's real data is never touched."));
        udPick = new Picker("Userdata partition", () -> prefs.edit().putString("udata", udPick.get()).apply());
        ud.addView(udPick.view, lp(-1, -2, 14));
        LinearLayout sz = new LinearLayout(this);
        sz.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout sc = vertical();
        sc.addView(m.text("Size of a new partition", 15, m.onSurface, 600));
        sc.addView(m.body("Gigabytes, stored sparse"), lp(-2, -2, 2));
        sz.addView(sc, new LinearLayout.LayoutParams(0, -2, 1));
        sizeGb = field(String.valueOf(prefs.getInt("sizeGb", 16)), InputType.TYPE_CLASS_NUMBER, 84);
        sizeGb.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams zp = new LinearLayout.LayoutParams(-2, -2);
        zp.leftMargin = m.dp(16);
        sz.addView(sizeGb, zp);
        ud.addView(sz, lp(-1, -2, 14));
        Widgets.Flow udRow = new Widgets.Flow(this, m.dp(8));
        udRow.addView(btn("New partition", Widgets.TONAL, new Icon(Icon.PLUS, 0), v -> ask("Name of the new partition", "data" + (udPick.items.size() + 1), n ->
            task("userdata", () -> doUserdata(n)))), new ViewGroupLP(m.dp(46)));
        udRow.addView(btn("Reset", Widgets.TEXT, null, v -> confirm(
            "Erase the selected partition and create it fresh? Your phone's real data is not touched.",
            () -> task("userdata", () -> doUserdata(udPick.get())))), new ViewGroupLP(m.dp(46)));
        udRow.addView(btn("Rename", Widgets.TEXT, null, v -> ask("Rename partition", udPick.get(), n ->
            task("rename", () -> rename("userdata", udPick.get(), ".img", n, "udata")))), new ViewGroupLP(m.dp(46)));
        udRow.addView(btn("Resize…", Widgets.TEXT, null, v -> askGrowGb(udPick.get())), new ViewGroupLP(m.dp(46)));
        udRow.addView(btn("Delete", Widgets.DANGER, null, v -> confirm(
            "Delete the selected userdata partition? All its apps, accounts and settings are erased and the "
                + "space is freed. Your phone's real data and the system images are not touched.",
            () -> task("delete userdata", () -> doDeleteUserdata(udPick.get())))), new ViewGroupLP(m.dp(46)));
        ud.addView(udRow, lp(-1, -2, 14));
        udataManager = vertical();
        ud.addView(udataManager, lp(-1, -2, 8));
        c.addView(ud, lp(-1, -2, 10));

        c.addView(section("Userdata backups"), lp(-2, -2, 28));
        LinearLayout bk = card(m.containerLow, 28, 18);
        bk.addView(m.body("Back up the selected userdata to a compressed archive inside the image store. "
                + "Restoring replaces the partition file; the guest must be returned to the host first."));
        backupPick = new Picker("Backup archive", null);
        bk.addView(backupPick.view, lp(-1, -2, 14));
        backupManager = vertical();
        bk.addView(backupManager, lp(-1, -2, 8));
        Widgets.Flow bkRow = new Widgets.Flow(this, m.dp(8));
        bkRow.addView(btn("Backup selected", Widgets.TONAL, null, v -> {
            String name = udPick.get();
            if (name.isEmpty()) { toast("Select a userdata partition first"); return; }
            confirm(L.f("Back up userdata '%s'? This reads the whole partition and can take a few minutes.", name),
                () -> task("backup userdata", () -> backupUserdata(name)));
        }), new ViewGroupLP(m.dp(46)));
        bkRow.addView(btn("Restore", Widgets.TEXT, null, v -> {
            String b = backupPick.get();
            if (b.isEmpty()) { toast("No backup selected"); return; }
            confirm(L.f("Restore '%s' over the selected userdata? The current partition file is replaced.", b),
                () -> task("restore userdata", () -> restoreUserdata(b)));
        }), new ViewGroupLP(m.dp(46)));
        bkRow.addView(btn("Delete backup", Widgets.DANGER, null, v -> {
            String b = backupPick.get();
            if (b.isEmpty()) return;
            confirm(L.f("Delete backup '%s'?", b), () -> task("delete backup", () -> deleteBackup(b)));
        }), new ViewGroupLP(m.dp(46)));
        bkRow.addView(btn("Import…", Widgets.TEXT, null, v -> pick(PICK_BACKUP_IMPORT)), new ViewGroupLP(m.dp(46)));
        bk.addView(bkRow, lp(-1, -2, 14));
        c.addView(bk, lp(-1, -2, 10));

        c.addView(section("File overlays"), lp(-2, -2, 28));
        LinearLayout ov = card(m.containerLow, 28, 18);
        ov.addView(m.body("Replace one file inside the guest with your own patched jar, apk or library."));
        Widgets.Flow ovRow = new Widgets.Flow(this, m.dp(8));
        ovRow.addView(btn("Add file", Widgets.TONAL, new Icon(Icon.PLUS, 0), v -> pick(PICK_OVERLAY)), new ViewGroupLP(m.dp(46)));
        ovRow.addView(btn("Clear all", Widgets.DANGER, null, v -> task("overlays", () -> {
            Root.run("rm -rf " + S + "/overlays/* " + S + "/overlays.txt");
            log("overlays cleared");
        })), new ViewGroupLP(m.dp(46)));
        ov.addView(ovRow, lp(-1, -2, 14));
        c.addView(ov, lp(-1, -2, 10));
        return c;
    }

    /** Layout params with the height used by the button rows. */
    private static final class ViewGroupLP extends android.view.ViewGroup.LayoutParams {
        ViewGroupLP(int h) { super(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, h); }
    }

    // ------------------------------------------------------------------ page 3: Catalog

    private View buildCatalogPage() {
        LinearLayout c = pageBox();
        header(c, "DOWNLOADS", "GSI catalog", "Download a system image directly on the phone. The default list comes from the gsi-sources repository; you can add your own sources.json.");

        c.addView(section("Sources"), lp(-2, -2, 24));
        LinearLayout sources = card(m.containerLow, 28, 18);
        catalogSources = vertical();
        sources.addView(catalogSources);
        Widgets.Flow row = new Widgets.Flow(this, m.dp(8));
        row.addView(btn("Refresh", Widgets.TONAL, null, v -> loadCatalog()), new ViewGroupLP(m.dp(46)));
        row.addView(btn("Add source URL…", Widgets.TEXT, new Icon(Icon.PLUS, 0), v -> addSourceUrl()), new ViewGroupLP(m.dp(46)));
        row.addView(btn("Import sources.json…", Widgets.TEXT, null, v -> pick(PICK_SOURCES)), new ViewGroupLP(m.dp(46)));
        row.addView(btn("Cancel download", Widgets.DANGER, null, v -> {
            if (!downloadRunning) { toast("No download is running"); return; }
            DownloadService.cancel(this);
            toast("Cancelling…");
        }), new ViewGroupLP(m.dp(46)));
        sources.addView(row, lp(-1, -2, 14));
        sources.addView(m.body("The official default is github.com/Raed3300/gsi-sources. Custom sources can be a URL or a local JSON file."), lp(-1, -2, 8));
        c.addView(sources, lp(-1, -2, 10));

        c.addView(section("Queue"), lp(-2, -2, 16));
        LinearLayout qc = card(m.containerLow, 28, 18);
        queueStatus = m.body("No queued downloads");
        queueStatus.setTextSize(13);
        qc.addView(queueStatus);
        Widgets.Flow qr = new Widgets.Flow(this, m.dp(8));
        qr.addView(btn("Pause queue", Widgets.TONAL, null, v -> { DownloadService.pause(this); refreshQueueUi(); }),
                new ViewGroupLP(m.dp(46)));
        qr.addView(btn("Resume queue", Widgets.TONAL, null, v -> { DownloadService.resume(this); refreshQueueUi(); }),
                new ViewGroupLP(m.dp(46)));
        qr.addView(btn("Clear queue", Widgets.DANGER, null, v -> confirm(
                "Remove every queued download and cancel the active one?", () -> {
                    DownloadService.clearQueue(this);
                    refreshQueueUi();
                    renderCatalog();
                })), new ViewGroupLP(m.dp(46)));
        qc.addView(qr, lp(-1, -2, 12));
        queueBox = vertical();
        qc.addView(queueBox, lp(-1, -2, 6));
        queueWifiOnly = new M3Switch(m);
        queueWifiOnly.setChecked(DownloadService.wifiOnly(this));
        queueWifiOnly.setListener((sw, on) -> {
            if (queueUiLock) return;
            DownloadService.setWifiOnly(this, on);
            if (!on) DownloadService.pump(this);
            refreshQueueUi();
        });
        qc.addView(switchRow("Wi-Fi only", "Wait for Wi-Fi before starting the next download", queueWifiOnly),
                lp(-1, -2, 10));
        c.addView(qc, lp(-1, -2, 10));

        catalogStatus = m.body("Loading catalog…");
        catalogStatus.setTextSize(14);
        c.addView(catalogStatus, lp(-1, -2, 16));

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(m.shape(m.containerHigh, 28));
        searchBox.setPadding(m.dp(18), 0, m.dp(18), 0);
        searchBox.addView(Widgets.iconView(m, Icon.SEARCH, m.onSurfaceVariant, 22));
        catalogSearchBox = new EditText(this);
        setHint(catalogSearchBox, "Search Android version, variant, source…");
        catalogSearchBox.setSingleLine(true);
        catalogSearchBox.setTextSize(16);
        catalogSearchBox.setTextColor(m.onSurface);
        catalogSearchBox.setHintTextColor(m.onSurfaceVariant);
        catalogSearchBox.setBackground(null);
        catalogSearchBox.setPadding(m.dp(12), m.dp(14), 0, m.dp(14));
        catalogSearchBox.setContentDescription("Search GSI catalog");
        catalogSearchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                catalogQuery = e.toString().trim();
                renderCatalog();
            }
        });
        searchBox.addView(catalogSearchBox, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(searchBox, lp(-1, m.dp(56), 10));

        catalogVerified = new M3Switch(m);
        catalogVerified.setListener((s, on) -> {
            catalogVerifiedOnly = on;
            renderCatalog();
        });
        c.addView(switchRow("Verified only", "Only entries with a published SHA-256", catalogVerified), lp(-1, -2, 10));

        c.addView(section("Available images"), lp(-2, -2, 10));
        catalogList = vertical();
        c.addView(catalogList, lp(-1, -2, 10));
        rebuildSources();
        loadCatalog();
        return c;
    }

    private void rebuildSources() {
        if (catalogSources == null) return;
        catalogSources.removeAllViews();
        List<Sources.Source> sources = Sources.list(this);
        for (int i = 0; i < sources.size(); i++) {
            final int index = i;
            Sources.Source s = sources.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout col = vertical();
            col.addView(m.text(s.name, 15, m.onSurface, 650));
            String detail = s.file != null ? "local JSON" : s.url;
            TextView d = m.body(detail);
            d.setTextSize(12);
            col.addView(d, lp(-2, -2, 2));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            if (index > 0) {
                M3Switch enabled = new M3Switch(m);
                enabled.setChecked(s.enabled);
                enabled.setListener((sw, on) -> {
                    Sources.setEnabled(this, index, on);
                    loadCatalog();
                });
                LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-2, -2);
                ep.leftMargin = m.dp(8);
                row.addView(enabled, ep);
                row.addView(btn("Remove", Widgets.DANGER, null, v ->
                    confirm(L.f("Remove the source \"%s\"?", s.name), () -> {
                        Sources.remove(this, index);
                        rebuildSources();
                        loadCatalog();
                    })), new LinearLayout.LayoutParams(-2, m.dp(40)));
            }
            catalogSources.addView(row, lp(-1, -2, i == 0 ? 0 : 12));
        }
    }

    private void addSourceUrl() {
        LinearLayout box = vertical();
        EditText name = field("", InputType.TYPE_CLASS_TEXT, 0);
        setHint(name, "Source name");
        EditText url = field("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, 0);
        setHint(url, "https://example.com/sources.json");
        box.addView(name);
        box.addView(url, lp(-1, -2, 10));
        dialog("Add GSI source", null, box, "Add", () -> {
            String u = url.getText().toString().trim();
            String n = name.getText().toString().trim();
            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                toast("Source URL must start with http:// or https://");
                return;
            }
            toast("Checking source…");
            new Thread(() -> {
                try {
                    int count = Sources.countUrl(u);
                    Sources.addUrl(this, n, u);
                    runOnUiThread(() -> {
                        rebuildSources();
                        loadCatalog();
                        toastf("%d images added", count);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> toastf("Source rejected: %s", e.getMessage()));
                }
            }).start();
        }, "Cancel");
    }

    private void loadCatalog() {
        if (catalogLoading) return;
        catalogLoading = true;
        if (catalogStatus != null) setText(catalogStatus, "Loading sources…");
        new Thread(() -> {
            List<Sources.Entry> entries = new ArrayList<>();
            StringBuilder errors = new StringBuilder();
            int enabled = 0;
            for (Sources.Source source : Sources.list(this)) {
                if (!source.enabled) continue;
                enabled++;
                try {
                    entries.addAll(Sources.fetch(this, source));
                } catch (Exception e) {
                    if (errors.length() > 0) errors.append("  ·  ");
                    errors.append(source.name).append(": ").append(e.getMessage());
                }
            }
            entries.sort((a, b) -> {
                int byName = a.name.compareToIgnoreCase(b.name);
                return byName != 0 ? byName : b.version.compareToIgnoreCase(a.version);
            });
            final List<Sources.Entry> found = entries;
            final String error = errors.toString();
            final int sourceCount = enabled;
            runOnUiThread(() -> {
                catalogLoading = false;
                if (catalogStatus == null) return;
                String statusText;
                if (found.isEmpty()) {
                    statusText = error.isEmpty() ? L.t("No images in these sources.") : L.f("Could not load: %s", error);
                } else {
                    statusText = L.f("%d images from %d source(s)", found.size(), sourceCount)
                            + (error.isEmpty() ? "" : L.f(" · some sources failed: %s", error));
                }
                setText(catalogStatus, statusText);
                catalogEntries.clear();
                catalogEntries.addAll(found);
                renderCatalog();
            });
        }).start();
    }

    private void renderCatalog() {
        if (catalogList == null) return;
        catalogList.removeAllViews();
        String selected = prefs.getString("image", "");
        int shown = 0;
        for (Sources.Entry entry : catalogEntries) {
            if (!entry.matches(catalogQuery)) continue;
            if (catalogVerifiedOnly && !entry.verified()) continue;
            shown++;
            LinearLayout card = card(m.containerLow, 26, 18);
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout col = vertical();
            col.addView(m.text(entry.label(), 17, m.onSurface, 700));

            StringBuilder meta = new StringBuilder();
            if (!entry.android.isEmpty()) meta.append(entry.android);
            if (!entry.format.isEmpty()) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(entry.format.toUpperCase());
            }
            if (!entry.arch.isEmpty()) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(entry.arch);
            }
            if (entry.size > 0) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(Names.humanBytes(entry.size));
            }
            if (!entry.date.isEmpty()) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(entry.date);
            }
            col.addView(m.body(meta.toString()), lp(-2, -2, 2));
            top.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            boolean isSelected = selected.equals(GsiDownload.slug(entry));
            boolean isQueued = DownloadQueue.contains(DownloadQueue.decode(
                    prefs.getString(DownloadQueue.KEY, "[]")), GsiDownload.slug(entry));
            MorphButton action = btn(isSelected ? "Downloaded" : (isQueued ? "Queued" : "Download"),
                    (isSelected || isQueued) ? Widgets.TEXT : Widgets.TONAL, null, v -> {
                        if (isQueued) toast("Already queued");
                        else startCatalogDownload(entry);
                    });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, m.dp(44));
            ap.leftMargin = m.dp(12);
            top.addView(action, ap);
            card.addView(top);

            StringBuilder detail = new StringBuilder(entry.source);
            if (entry.urls.size() > 1) detail.append(" · ").append(entry.urls.size()).append(" ").append(L.t("mirrors"));
            if (entry.verified()) detail.append(" · SHA-256 ✓");
            else detail.append(" · ").append(L.t("unverified"));
            if (!entry.notes.isEmpty()) detail.append(" · ").append(entry.notes);
            card.addView(m.body(detail.toString()), lp(-1, -2, 8));
            catalogList.addView(card, lp(-1, -2, 10));
        }
        if (shown == 0) {
            catalogList.addView(m.body(catalogEntries.isEmpty()
                    ? "No images loaded yet."
                    : "No images match this search."), lp(-1, -2, 10));
        }
    }

    private void startCatalogDownload(Sources.Entry entry) {
        if (DownloadQueue.contains(DownloadQueue.decode(prefs.getString(DownloadQueue.KEY, "[]")), GsiDownload.slug(entry))) {
            toast("Already queued");
            return;
        }
        String space = entry.size > 0
                ? "\n\n" + L.f("Download size: %s. The download and extraction need free space in the app cache and image store.",
                        Names.humanBytes(entry.size))
                : "\n\n" + L.t("Free space is checked before the download starts.");
        confirm(L.f("Download %s?", entry.label()) + "\n\n"
                + L.t("The image is written to GsiBoot's private system-image store, not to your phone's system partition.") + space, () -> {
            log("queued download: " + entry.label());
            if (DownloadService.enqueue(this, entry)) {
                if (catalogStatus != null) setText(catalogStatus, L.f("Queued: %s", entry.label()));
                refreshQueueUi();
                renderCatalog();
            } else {
                toast("Already queued");
            }
        });
    }

    private void refreshQueueUi() {
        if (queueStatus == null) return;
        List<Sources.Entry> queue = DownloadQueue.decode(prefs.getString(DownloadQueue.KEY, "[]"));
        boolean paused = prefs.getBoolean(DownloadQueue.PAUSED_KEY, false);
        boolean wifiOnly = prefs.getBoolean(DownloadQueue.WIFI_KEY, false);
        boolean wifi = !wifiOnly || DownloadService.isWifi(this);
        StringBuilder sb = new StringBuilder();
        sb.append(L.t("Queue")).append(": ").append(queue.size());
        if (paused) sb.append(" · ").append(L.t("Paused"));
        if (!wifi) sb.append(" · ").append(L.t("Waiting for Wi-Fi"));
        sb.append("\n");
        if (queue.isEmpty()) sb.append(L.t("No queued downloads"));
        else sb.append(DownloadQueue.summary(queue));
        setText(queueStatus, sb.toString());
        if (queueWifiOnly != null) {
            queueUiLock = true;
            queueWifiOnly.setChecked(wifiOnly);
            queueUiLock = false;
        }
        if (queueBox != null) {
            queueBox.removeAllViews();
            for (final Sources.Entry e : queue) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, m.dp(6), 0, m.dp(6));
                TextView label = m.text(e.label(), 14, m.onSurface, 600);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(btn("Remove", Widgets.TEXT, null, v -> {
                    List<Sources.Entry> current = DownloadQueue.decode(prefs.getString(DownloadQueue.KEY, "[]"));
                    if (DownloadQueue.remove(current, GsiDownload.slug(e))) {
                        prefs.edit().putString(DownloadQueue.KEY, DownloadQueue.encode(current)).apply();
                        log("removed from queue: " + e.label());
                    }
                    refreshQueueUi();
                    renderCatalog();
                }), new LinearLayout.LayoutParams(-2, m.dp(36)));
                queueBox.addView(row);
            }
        }
    }

    // ------------------------------------------------------------------ page 5: Settings

    private View buildSettingsPage() {
        LinearLayout c = pageBox();
        header(c, "SETUP", "Settings", "Choose how GsiBoot gets root, install the runtime tools, and prepare Shizuku.");

        c.addView(section("Appearance"), lp(-2, -2, 24));
        LinearLayout ac = card(m.containerLow, 28, 18);
        Picker themePick = new Picker("App theme", null);
        themePick.set(Arrays.asList("Material 3", "MiuiX"), m.miuix ? "MiuiX" : "Material 3");
        themePick.view.setOnClickListener(v -> showThemeChooser());
        ac.addView(themePick.view, new LinearLayout.LayoutParams(-1, -2));
        ac.addView(m.body("Material 3 uses wallpaper colours and expressive shapes. MiuiX uses the "
                + "HyperOS blue accent, flatter cards and fixed rounded buttons. The choice applies to this device."),
                lp(-1, -2, 12));
        c.addView(ac, lp(-1, -2, 10));
        c.addView(languageCard(), lp(-1, -2, 0));

        c.addView(section("Root method"), lp(-2, -2, 28));
        LinearLayout rc = card(m.containerLow, 28, 18);
        rootPick = new Picker("Root method", this::applyRootMethod);
        rootPick.set(Arrays.asList(Root.METHOD_LABELS), labelForMethod(Root.method()));
        rc.addView(rootPick.view, new LinearLayout.LayoutParams(-1, -2));
        rc.addView(m.body("Automatic uses the LSPrivilege temporary root when its socket is active, then falls back to su. "
                + "Root manager always uses su (Magisk, KernelSU or APatch). Temporary root never falls back to su."),
                lp(-1, -2, 12));
        rc.addView(m.body("Temporary root leaves SELinux permissive until a full reboot. Reboot when you are done."),
                lp(-1, -2, 8));
        rootTestStatus = m.body("Root has not been tested yet.");
        rc.addView(rootTestStatus, lp(-1, -2, 10));
        rc.addView(btn("Test root", Widgets.TONAL, null, v -> task("root test", this::doSetup)),
                lp(-1, m.dp(46), 10));
        c.addView(rc, lp(-1, -2, 10));

        c.addView(section("BusyBox"), lp(-2, -2, 28));
        LinearLayout bc = card(m.containerLow, 28, 18);
        busyboxStatus = m.body("Checking…");
        bc.addView(busyboxStatus);
        bc.addView(m.body("GsiBoot downloads a static ARM64 BusyBox from the busybox-static project. It provides losetup, "
                + "nsenter, mke2fs and the other applets the guest scripts need when no root manager is installed."),
                lp(-1, -2, 8));
        bc.addView(btn("Download / reinstall BusyBox", Widgets.TONAL, null, v -> task("busybox", () -> {
            Busybox.install(this, this::log, true);
            runOnUiThread(this::refreshSettingsUi);
        })), lp(-1, m.dp(48), 14));
        c.addView(bc, lp(-1, -2, 10));

        c.addView(section("Shizuku"), lp(-2, -2, 28));
        LinearLayout sc = card(m.containerLow, 28, 18);
        shizukuStatus = m.body("Checking…");
        sc.addView(shizukuStatus);
        sc.addView(m.body("Shizuku is optional and cannot replace root for booting a guest. It is useful for granting "
                + "ADB-level access to setup tools without a PC cable."), lp(-1, -2, 8));
        Widgets.Flow sh = new Widgets.Flow(this, m.dp(8));
        sh.addView(btn("Get Shizuku", Widgets.TONAL, null, v ->
                openUrl("https://shizuku.rikka.app/download/")), new ViewGroupLP(m.dp(46)));
        sh.addView(btn("Open Shizuku", Widgets.TEXT, null, v -> openShizuku()), new ViewGroupLP(m.dp(46)));
        sh.addView(btn("Check again", Widgets.TEXT, null, v -> {
            refreshSettingsUi();
            toast(isShizukuInstalled() ? "Shizuku is installed" : "Shizuku is not installed");
        }), new ViewGroupLP(m.dp(46)));
        sh.addView(btn("Setup help", Widgets.TEXT, null, v -> showShizukuHelp()), new ViewGroupLP(m.dp(46)));
        sc.addView(sh, lp(-1, -2, 14));
        c.addView(sc, lp(-1, -2, 10));

        c.addView(section("Updates"), lp(-2, -2, 28));
        LinearLayout uc = card(m.containerLow, 28, 18);
        uc.addView(m.body("Installed version: " + Diagnostics.version(this)));
        uc.addView(m.body("GsiBoot checks the GitHub releases page and never downloads or installs an APK by itself."),
                lp(-1, -2, 8));
        Widgets.Flow uh = new Widgets.Flow(this, m.dp(8));
        uh.addView(btn("Check for updates", Widgets.TONAL, null, v -> task("update check", this::checkForUpdates)),
                new ViewGroupLP(m.dp(46)));
        uh.addView(btn("Releases", Widgets.TEXT, null, v -> openUrl(Update.releasesUrl())), new ViewGroupLP(m.dp(46)));
        uh.addView(btn("Setup guide", Widgets.TEXT, null, v -> showOnboarding(0)), new ViewGroupLP(m.dp(46)));
        uc.addView(uh, lp(-1, -2, 14));
        c.addView(uc, lp(-1, -2, 10));

        refreshSettingsUi();
        return c;
    }

    private void applyRootMethod() {
        if (settingsLock) return;
        String label = rootPick.get();
        String value = Root.METHOD_AUTO;
        for (int i = 0; i < Root.METHOD_LABELS.length; i++) {
            if (Root.METHOD_LABELS[i].equals(label)) value = Root.METHOD_VALUES[i];
        }
        Root.setMethod(this, value);
        log("root method: " + label);
        refresh();
    }

    private static String labelForMethod(String value) {
        for (int i = 0; i < Root.METHOD_VALUES.length; i++) {
            if (Root.METHOD_VALUES[i].equals(value)) return Root.METHOD_LABELS[i];
        }
        return Root.METHOD_LABELS[0];
    }

    private void refreshSettingsUi() {
        if (rootPick != null) {
            settingsLock = true;
            rootPick.select(labelForMethod(Root.method()));
            settingsLock = false;
        }
        if (busyboxStatus != null) {
            setText(busyboxStatus, busyboxReady
                    ? (busyboxStaged ? L.f("BusyBox is available at %s", Busybox.STAGE_PATH)
                        : L.t("BusyBox is available (from the root manager)"))
                    : "Not installed yet. Use the button below to download it.");
        }
        if (shizukuStatus != null) {
            setText(shizukuStatus, isShizukuInstalled() ? "Shizuku is installed." : "Shizuku is not installed.");
        }
    }

    private boolean isShizukuInstalled() {
        try {
            getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void openShizuku() {
        Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
        if (i == null) {
            toast("Install Shizuku first");
            openUrl("https://shizuku.rikka.app/download/");
            return;
        }
        startActivity(i);
    }

    private void showShizukuHelp() {
        dialog("Shizuku (optional)", "Shizuku is optional tooling and does not grant root or boot a guest. "
                + "GsiBoot still needs Magisk/KernelSU/APatch or its LSPrivilege temporary root.\n\n"
                + "1. Install Shizuku from the official site.\n\n"
                + "2. Enable Developer options → Wireless debugging.\n\n"
                + "3. Open Shizuku and choose \"Start via Wireless debugging\", or connect USB and run:\n"
                + "adb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n"
                + "4. Grant Shizuku to apps that ask for it.",
                null, "Open site", () -> openUrl("https://shizuku.rikka.app/"), "Close");
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("No browser available");
        }
    }

    // ------------------------------------------------------------------ page 4: Fixes

    private View buildFixesPage() {
        LinearLayout c = pageBox();
        header(c, "PATCHES", "Fixes", "Choose what is applied when the guest boots. With none selected it boots completely stock.");
        fixSummary = m.text("", 14, m.primary, 700);
        c.addView(fixSummary, lp(-2, -2, 12));

        // Library file
        Map<String, String> groups = new LinkedHashMap<>();
        List<String[]> fixes = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("overlay_library.txt")))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                String[] f = line.split("\\|", -1);
                if (f[0].equals("group") && f.length >= 3) groups.put(f[1], f[2]);
                else if (f[0].equals("fix") && f.length >= 6) fixes.add(f);
                else if (f[0].equals("bundle") && f.length >= 4) bundles.add(f);
            }
        } catch (IOException e) {
            c.addView(m.body(L.f("overlay library missing: %s", e)), lp(-2, -2, 16));
            return c;
        }
        for (String[] f : fixes) if (!groups.containsKey(f[2])) groups.put(f[2], "");

        // Bundles
        c.addView(section("Bundles"), lp(-2, -2, 22));
        LinearLayout bc = card(m.containerLow, 28, 18);
        bc.addView(m.body("A ready-made set for one phone and image. Tap to select it."));
        Widgets.Flow flow = new Widgets.Flow(this, m.dp(8));
        flow.addView(chip("Stock (none)", ""), new ViewGroupLP(m.dp(40)));
        for (String[] b : bundles) flow.addView(chip(b[2], b[3]), new ViewGroupLP(m.dp(40)));
        bc.addView(flow, lp(-1, -2, 14));
        c.addView(bc, lp(-1, -2, 10));

        // Profiles
        c.addView(section("My profiles"), lp(-2, -2, 26));
        LinearLayout pc = card(m.containerLow, 28, 18);
        profilePick = new Picker("Saved profile", null);
        reloadProfiles();
        pc.addView(profilePick.view, new LinearLayout.LayoutParams(-1, -2));
        Widgets.Flow pr = new Widgets.Flow(this, m.dp(8));
        pr.addView(btn("Load", Widgets.TONAL, null, v -> {
            String csv = profileCsv(profilePick.get());
            if (csv != null) setSelection(csv);
        }), new ViewGroupLP(m.dp(46)));
        pr.addView(btn("Save current…", Widgets.TEXT, null, v -> ask("Profile name", profilePick.get(), n -> {
            Map<String, String> mp = profiles();
            mp.put(n, selectedFixes());
            storeProfiles(mp);
            reloadProfiles();
            profilePick.select(n);
        })), new ViewGroupLP(m.dp(46)));
        pr.addView(btn("Delete", Widgets.DANGER, null, v -> {
            Map<String, String> mp = profiles();
            if (mp.remove(profilePick.get()) != null) { storeProfiles(mp); reloadProfiles(); }
        }), new ViewGroupLP(m.dp(46)));
        pc.addView(pr, lp(-1, -2, 14));
        pc.addView(m.body("Save your custom patch sets to a file, or import patch sets made on another device."), lp(-1, -2, 10));
        Widgets.Flow pf = new Widgets.Flow(this, m.dp(8));
        pf.addView(btn("Export to file…", Widgets.TEXT, null, v -> exportProfiles()), new ViewGroupLP(m.dp(46)));
        pf.addView(btn("Import from file…", Widgets.TEXT, null, v -> pick(PICK_IMPORT)), new ViewGroupLP(m.dp(46)));
        pc.addView(pf, lp(-1, -2, 10));
        c.addView(pc, lp(-1, -2, 10));

        // Search
        c.addView(section("All fixes"), lp(-2, -2, 26));
        LinearLayout sbox = new LinearLayout(this);
        sbox.setGravity(Gravity.CENTER_VERTICAL);
        sbox.setBackground(m.shape(m.containerHigh, 28));
        sbox.setPadding(m.dp(18), 0, m.dp(18), 0);
        sbox.addView(Widgets.iconView(m, Icon.SEARCH, m.onSurfaceVariant, 22));
        EditText search = new EditText(this);
        setHint(search, "Search fixes");
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(m.onSurface);
        search.setHintTextColor(m.onSurfaceVariant);
        search.setBackground(null);
        search.setPadding(m.dp(12), m.dp(14), 0, m.dp(14));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                filter = e.toString().trim().toLowerCase();
                for (Runnable r : groupFilters) r.run();
            }
        });
        sbox.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(sbox, lp(-1, m.dp(56), 10));

        String saved = "," + prefs.getString("overlays", "") + ",";
        for (Map.Entry<String, String> g : groups.entrySet()) {
            final List<String> ids = new ArrayList<>();
            for (String[] f : fixes) if (f[2].equals(g.getKey())) ids.add(f[1]);
            if (ids.isEmpty()) continue;

            final LinearLayout gc = card(m.containerLow, 28, 6);
            // header
            LinearLayout hd = new LinearLayout(this);
            hd.setGravity(Gravity.CENTER_VERTICAL);
            hd.setPadding(m.dp(14), m.dp(14), m.dp(10), m.dp(14));
            hd.setClickable(true);
            hd.addView(m.text(g.getKey(), 17, m.onSurface, 700), new LinearLayout.LayoutParams(0, -2, 1));
            final TextView badge = m.text("", 12, m.onSurfaceVariant, 700);
            badge.setPadding(m.dp(12), m.dp(6), m.dp(12), m.dp(6));
            hd.addView(badge, new LinearLayout.LayoutParams(-2, -2));
            final ImageView chev = Widgets.iconView(m, Icon.CHEVRON, m.onSurfaceVariant, 24);
            LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(m.dp(24), m.dp(24));
            chp.leftMargin = m.dp(8);
            hd.addView(chev, chp);
            gc.addView(hd);

            final LinearLayout body = vertical();
            body.setPadding(m.dp(14), 0, m.dp(10), m.dp(8));
            body.setVisibility(View.GONE);
            if (!g.getValue().isEmpty()) body.addView(m.body(g.getValue()));
            Widgets.Flow bar = new Widgets.Flow(this, m.dp(8));
            bar.addView(btn("All on", Widgets.TONAL, null, v -> setGroup(ids, true)), new ViewGroupLP(m.dp(38)));
            bar.addView(btn("All off", Widgets.TEXT, null, v -> setGroup(ids, false)), new ViewGroupLP(m.dp(38)));
            body.addView(bar, lp(-1, -2, 10));

            for (String[] f : fixes) {
                if (!f[2].equals(g.getKey())) continue;
                final String id = f[1];
                M3Switch sw = new M3Switch(m);
                sw.setChecked(saved.contains("," + id + ","));
                sw.setListener((s, on) -> fixChanged(id, on));
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, m.dp(12), 0, m.dp(12));
                LinearLayout col = vertical();
                col.addView(m.text(f[3], 15, m.onSurface, 650));
                col.addView(m.body(f[4]), lp(-1, -2, 3));
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(-2, -2);
                swp.leftMargin = m.dp(14);
                row.addView(sw, swp);
                row.setOnClickListener(v -> sw.performClick());
                body.addView(row, lp(-1, -2, 2));
                fixBoxes.put(id, sw);
                fixRequires.put(id, f[5]);
                fixRows.put(id, row);
                fixHay.put(id, (f[1] + " " + f[3] + " " + f[4]).toLowerCase());
            }
            gc.addView(body);

            final Runnable update = () -> {
                int on = 0;
                for (String id : ids) if (fixBoxes.get(id).isChecked()) on++;
                setText(badge, on + " / " + ids.size());
                badge.setTextColor(on > 0 ? m.onPrimaryContainer : m.onSurfaceVariant);
                badge.setBackground(m.shape(on > 0 ? m.primaryContainer : m.containerHighest, 14));
            };
            hd.setOnClickListener(v -> {
                boolean open = body.getVisibility() != View.VISIBLE;
                body.setVisibility(open ? View.VISIBLE : View.GONE);
                chev.animate().rotation(open ? 180f : 0f).setDuration(240).start();
            });
            groupFilters.add(() -> {
                boolean any = false;
                for (String id : ids) {
                    boolean show = filter.isEmpty() || fixHay.get(id).contains(filter);
                    fixRows.get(id).setVisibility(show ? View.VISIBLE : View.GONE);
                    any |= show;
                }
                gc.setVisibility(any ? View.VISIBLE : View.GONE);
                if (!filter.isEmpty() && any) {
                    body.setVisibility(View.VISIBLE);
                    chev.setRotation(180f);
                }
            });
            headerUpdaters.add(update);
            update.run();
            c.addView(gc, lp(-1, -2, 10));
        }
        refreshGroupHeaders();
        return c;
    }

    private TextView chip(String label, String csv) {
        TextView t = m.text(label, 14, m.onSurfaceVariant, 600);
        t.setGravity(Gravity.CENTER);
        t.setPadding(m.dp(16), 0, m.dp(16), 0);
        t.setClickable(true);
        t.setOnClickListener(v -> setSelection(csv));
        chips.add(new Object[] {t, csv});
        return t;
    }

    private void updateChips() {
        String cur = selectedFixes();
        for (Object[] ch : chips) {
            TextView t = (TextView) ch[0];
            boolean on = sameSet(cur, (String) ch[1]);
            t.setBackground(on ? m.shape(m.secondaryContainer, 14) : m.outlined(0, m.outlineVariant, 14, 1));
            t.setTextColor(on ? m.onSecondaryContainer : m.onSurfaceVariant);
            t.setTypeface(m.tf(on ? 750 : 600));
        }
    }

    private static boolean sameSet(String a, String b) {
        java.util.Set<String> x = new java.util.HashSet<>(), y = new java.util.HashSet<>();
        for (String s : a.split(",")) if (!s.isEmpty()) x.add(s);
        for (String s : b.split(",")) if (!s.isEmpty()) y.add(s);
        return x.equals(y);
    }

    // ------------------------------------------------------------------ profiles + selection (logic unchanged)

    /** Profiles are stored in prefs as "name=csv" lines. */
    private Map<String, String> profiles() {
        Map<String, String> mp = new LinkedHashMap<>();
        for (String l : prefs.getString("profiles", "").split("\n")) {
            int i = l.indexOf('=');
            if (i > 0) mp.put(l.substring(0, i), l.substring(i + 1));
        }
        return mp;
    }

    private void storeProfiles(Map<String, String> mp) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : mp.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        prefs.edit().putString("profiles", sb.toString()).apply();
    }

    private String profileCsv(String name) { return profiles().get(name); }

    private void reloadProfiles() {
        profilePick.set(new ArrayList<>(profiles().keySet()), null);
    }

    /** Shares the saved custom patch sets as a plain-text file (one "name=fix1,fix2" per line). */
    private void exportProfiles() {
        if (profiles().isEmpty() && selectedFixes().isEmpty()) {
            toast("Select some patches first");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, "gsiboot-patches.txt");
        startActivityForResult(i, PICK_EXPORT);
    }

    private void exportProfiles(Uri uri) throws IOException {
        Map<String, String> mp = profiles();
        // With nothing saved yet, export the current selection so it can be shared directly.
        if (mp.isEmpty()) mp.put("custom", selectedFixes());
        StringBuilder sb = new StringBuilder();
        sb.append("# GsiBoot patch profiles\n");
        sb.append("# name=fix1,fix2,...\n");
        for (Map.Entry<String, String> e : mp.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("cannot open file");
            out.write(sb.toString().getBytes("UTF-8"));
        }
    }

    private void importProfiles(Uri uri) throws IOException {
        Map<String, String> mp = profiles();
        int n = 0;
        try (InputStream raw = getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("cannot read file");
            BufferedReader r = new BufferedReader(new InputStreamReader(raw, "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String name = clean(line.substring(0, eq));
                String csv = fixIds(line.substring(eq + 1));
                if (!name.isEmpty()) { mp.put(name, csv); n++; }
            }
        }
        if (n == 0) throw new IOException("no patch profiles found");
        storeProfiles(mp);
        reloadProfiles();
        toast(n + (n == 1 ? " patch profile" : " patch profiles") + " imported");
    }

    /** Drops anything that is not a fix id from an imported selection. */
    private static String fixIds(String csv) {
        StringBuilder sb = new StringBuilder();
        for (String s : csv.split(",")) {
            s = s.trim().replaceAll("[^A-Za-z0-9._-]", "");
            if (s.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }

    private void refreshGroupHeaders() {
        for (Runnable r : headerUpdaters) r.run();
        int on = 0;
        for (M3Switch s : fixBoxes.values()) if (s.isChecked()) on++;
        if (fixSummary != null) setText(fixSummary, L.f("%d of %d fixes enabled", on, fixBoxes.size()));
        updateChips();
    }

    private void setGroup(List<String> ids, boolean on) {
        fixLock = true;
        for (String id : ids) fixBoxes.get(id).setChecked(on);
        fixLock = false;
        for (String id : ids) fixChanged(id, on);
        refreshGroupHeaders();
        saveSettings();
    }

    private void setSelection(String csv) {
        fixLock = true;
        String wanted = "," + csv + ",";
        for (Map.Entry<String, M3Switch> e : fixBoxes.entrySet()) {
            e.getValue().setChecked(wanted.contains("," + e.getKey() + ","));
        }
        fixLock = false;
        refreshGroupHeaders();
        saveSettings();
    }

    /** Turning a fix on also turns on what it needs; turning one off turns off what needs it. */
    private void fixChanged(String id, boolean on) {
        if (fixLock) return;
        fixLock = true;
        for (Map.Entry<String, String> e : fixRequires.entrySet()) {
            if (on && e.getKey().equals(id)) {
                for (String d : e.getValue().split(",")) if (fixBoxes.containsKey(d)) fixBoxes.get(d).setChecked(true);
            } else if (!on && ("," + e.getValue() + ",").contains("," + id + ",")) {
                fixBoxes.get(e.getKey()).setChecked(false);
            }
        }
        fixLock = false;
        refreshGroupHeaders();
        saveSettings();
    }

    private String selectedFixes() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, M3Switch> e : fixBoxes.entrySet()) {
            if (e.getValue().isChecked()) sb.append(sb.length() > 0 ? "," : "").append(e.getKey());
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ boot profiles

    private BootProfiles.Profile snapshotProfile(String name) {
        String image = imagePick == null ? prefs.getString("image", "") : imagePick.get();
        String udata = udPick == null ? prefs.getString("udata", "") : udPick.get();
        return BootProfiles.snapshot(this, name, image, udata, selectedFixes(),
                shareMedia != null && shareMedia.isChecked(),
                permissive == null || permissive.isChecked(),
                timeoutSec == null ? 300 : parse(timeoutSec, 300),
                sizeGb == null ? 16 : parse(sizeGb, 16),
                Root.method());
    }

    private void reloadBootProfiles() {
        if (bootProfilePick == null) return;
        List<String> names = new ArrayList<>();
        for (BootProfiles.Profile p : BootProfiles.list(this)) names.add(p.name);
        bootProfilePick.set(names, prefs.getString("lastBootProfile", ""));
        updateBootProfileStatus();
    }

    private void updateBootProfileStatus() {
        if (bootProfileStatus == null) return;
        String name = bootProfilePick == null ? "" : bootProfilePick.get();
        BootProfiles.Profile p = BootProfiles.find(this, name);
        if (p == null) {
            setText(bootProfileStatus, "No boot profiles yet. Save the current setup to make switching guests one tap.");
            return;
        }
        String when = p.lastOk > 0
                ? L.f("Last successful boot: %s", android.text.format.DateFormat.format("MMM d, HH:mm", p.lastOk))
                : L.t("Not marked successful yet");
        setText(bootProfileStatus, p.summary() + "\n" + when);
    }

    private void loadBootProfile() {
        String name = bootProfilePick == null ? "" : bootProfilePick.get();
        BootProfiles.Profile p = BootProfiles.find(this, name);
        if (p == null) { toast("No boot profile selected"); return; }
        prefs.edit()
                .putString("image", p.image)
                .putString("udata", p.udata)
                .putBoolean("shareMedia", p.shareMedia)
                .putBoolean("permissive", p.permissive)
                .putInt("timeout", p.timeout)
                .putInt("sizeGb", p.sizeGb)
                .putString("overlays", p.fixes)
                .putString("lastBootProfile", p.name)
                .apply();
        Root.setMethod(this, p.rootMethod);
        if (shareMedia != null) shareMedia.setChecked(p.shareMedia);
        if (permissive != null) permissive.setChecked(p.permissive);
        if (timeoutSec != null) setText(timeoutSec, String.valueOf(p.timeout));
        if (sizeGb != null) setText(sizeGb, String.valueOf(p.sizeGb));
        setSelection(p.fixes);
        refresh();
        toastf("Loaded %s", p.name);
    }

    private void checkBootResult() {
        String out = Root.run("cat " + S + "/last_success_profile 2>/dev/null; "
                + "stat -c %Y " + S + "/last_success_profile 2>/dev/null");
        String[] lines = out.split("\\r?\\n");
        String name = lines.length > 0 ? lines[0].trim() : "";
        String stamp = lines.length > 1 ? lines[1].trim() : "";
        if (name.isEmpty()) return;
        String sig = name + "|" + stamp;
        if (sig.equals(prefs.getString("lastBootSuccessSig", ""))) return;
        prefs.edit().putString("lastBootSuccessSig", sig)
                .putString("lastBootProfile", name).apply();
        BootProfiles.markOk(this, name);
        if (bootProfileStatus != null) updateBootProfileStatus();
        log("last boot succeeded: " + name);
    }

    private void showThemeChooser() {
        LinearLayout box = vertical();
        final Dialog[] dlg = new Dialog[1];
        String[] labels = {"Material 3", "MiuiX"};
        String[] values = {M3.THEME_M3, M3.THEME_MIUIX};
        String current = prefs.getString("uiTheme", M3.THEME_M3);
        for (int i = 0; i < labels.length; i++) {
            final String value = values[i];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
            boolean on = value.equals(current);
            if (on) row.setBackground(m.shape(m.secondaryContainer, 20));
            row.addView(m.text(labels[i], 16, on ? m.onSecondaryContainer : m.onSurface, on ? 700 : 500),
                    new LinearLayout.LayoutParams(0, -2, 1));
            if (on) row.addView(Widgets.iconView(m, Icon.CHECK, m.onSecondaryContainer, 22));
            row.setOnClickListener(v -> {
                if (dlg[0] != null) dlg[0].dismiss();
                prefs.edit().putString("uiTheme", value).apply();
                recreate();
            });
            box.addView(row, lp(-1, -2, i == 0 ? 0 : 6));
        }
        dlg[0] = dialog("App theme", null, box, null, null, "Cancel");
    }

    // ------------------------------------------------------------------ storage manager

    private void cleanTemporary() {
        if (downloadRunning || DownloadQueue.sizeOf(prefs.getString(DownloadQueue.KEY, "[]")) > 0) {
            log("a download is queued or running; finish or cancel it first");
            return;
        }
        Root.run("rm -f " + S + "/images/*.part " + S + "/userdata/*.part " + S + "/backups/*.part; "
                + "rm -rf " + S + "/apex_cache/* 2>/dev/null");
        File cache = getCacheDir();
        File[] files = cache.listFiles();
        if (files != null) for (File f : files) deleteTree(f);
        log("temporary files cleared");
    }

    private static void deleteTree(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    private void backupUserdata(String name) throws Exception {
        if (name.isEmpty()) return;
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot create a backup"); return; }
        long free = FreeSpace.available(S);
        if (free >= 0 && free < (512L << 20)) {
            log("not enough free space for a backup (" + Names.humanBytes(free) + " free)");
            return;
        }
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date());
        String file = name + "-" + stamp + ".tgz";
        String out = Root.run("mkdir -p " + S + "/backups; cd " + S + "/userdata && "
                + busyboxCmd() + " tar -czf " + S + "/backups/" + file + " '" + name + ".img' 2>&1");
        if (Root.run("[ -s " + S + "/backups/" + file + " ] && echo yes").contains("yes")) {
            log("backup created: " + file + " (" + Root.run("stat -c %s " + S + "/backups/" + file).trim() + " bytes)");
            if (!out.isEmpty()) log(out);
        } else {
            log("backup failed" + (out.isEmpty() ? "" : ": " + out));
        }
    }

    private void restoreUserdata(String backup) throws Exception {
        if (backup.isEmpty()) return;
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot restore a backup"); return; }
        String first = Root.run(busyboxCmd() + " tar -tzf " + S + "/backups/" + backup + " 2>/dev/null | head -n 1").trim();
        if (!first.endsWith(".img") || first.contains("/")) {
            log("backup does not contain a userdata image: " + first);
            return;
        }
        String out = Root.run("mkdir -p " + S + "/userdata; cd " + S + "/userdata && "
                + busyboxCmd() + " tar -xzf " + S + "/backups/" + backup + " 2>&1");
        if (!out.isEmpty()) log(out);
        String name = first.substring(0, first.length() - 4);
        prefs.edit().putString("udata", name).apply();
        log("restored userdata '" + name + "' from " + backup);
    }

    private void deleteBackup(String backup) {
        if (backup.isEmpty()) return;
        Root.run("rm -f " + S + "/backups/" + backup);
        log("deleted backup " + backup);
    }

    private void verifyBackup(String backup) throws Exception {
        if (backup == null || backup.isEmpty()) return;
        String path = S + "/backups/" + backup;
        if (!Root.run("[ -f '" + path + "' ] && echo yes").contains("yes")) { log("backup not found: " + backup); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot verify backup"); return; }
        String bb = busyboxCmd();
        String first = Root.run(bb + " tar -tzf '" + path + "' 2>/dev/null | head -n 1").trim();
        String entry = Storage.backupImageEntry(first);
        if (entry.isEmpty()) { log("backup verification failed: no userdata image in " + backup); return; }
        String status = Root.run(bb + " tar -tzf '" + path + "' >/dev/null 2>&1; echo $?").trim();
        if (!"0".equals(status)) { log("backup verification failed: archive read error (" + status + ")"); return; }
        String count = Root.run(bb + " tar -tzf '" + path + "' 2>/dev/null | grep -c .").trim();
        log("backup verified: " + backup + " (" + entry + ", " + count + " entries)");
    }

    private void resizeUserdata(String name, int addGb) throws Exception {
        if (name == null || name.isEmpty()) return;
        if (guestRunningOrMounted()) { log("return to the host first"); return; }
        String path = S + "/userdata/" + name + ".img";
        if (!Root.run("[ -f '" + path + "' ] && echo yes").contains("yes")) { log("userdata not found: " + name); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot resize userdata"); return; }
        String bb = busyboxCmd();
        String resize = Root.run("if " + bb + " --list 2>/dev/null | grep -qx resize2fs; then echo bb; "
                + "elif command -v resize2fs >/dev/null 2>&1; then echo sys; else echo none; fi").trim();
        if ("none".equals(resize)) { log("resize2fs is not available on this ROM"); return; }
        String sizeText = Root.run("stat -c %s '" + path + "'").trim();
        long oldBytes;
        try { oldBytes = Long.parseLong(sizeText); } catch (Exception e) { log("could not read size of " + name); return; }
        long addBytes = (long) addGb * 1073741824L;
        long newBytes = oldBytes + addBytes;
        long newMiB = (newBytes + 1048575L) / 1048576L;
        log("growing userdata '" + name + "' by " + addGb + " GB (" + Names.humanBytes(oldBytes)
                + " -> " + Names.humanBytes(newBytes) + ")");
        String dd = Root.run("dd if=/dev/zero of='" + path + "' bs=1M count=0 seek=" + newMiB
                + " conv=notrunc 2>&1 | tail -n 2");
        if (!dd.isEmpty()) log(dd);
        String fsck = Root.run("if " + bb + " --list 2>/dev/null | grep -qx e2fsck; then " + bb + " e2fsck -fy '"
                + path + "'; elif command -v e2fsck >/dev/null 2>&1; then e2fsck -fy '" + path
                + "'; else true; fi 2>&1 | tail -n 4");
        if (!fsck.isEmpty()) log(fsck);
        String cmd = "bb".equals(resize) ? bb + " resize2fs '" + path + "'" : "resize2fs '" + path + "'";
        String out = Root.run(cmd + " 2>&1 | tail -n 6");
        if (!out.isEmpty()) log(out);
        log("resize finished; new size " + Names.humanBytes(Long.parseLong(Root.run("stat -c %s '" + path + "'").trim())));
        runOnUiThread(this::refresh);
    }

    private void findDuplicates() throws Exception {
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot hash files"); return; }
        String bb = busyboxCmd();
        String out = Root.run(bb + " sha256sum " + S + "/images/*.raw " + S + "/userdata/*.img " + S + "/backups/*.tgz 2>/dev/null");
        List<List<String>> groups = Storage.duplicateGroups(out);
        if (groups.isEmpty()) {
            log("no duplicate files found by SHA-256");
            runOnUiThread(() -> toast("No duplicates found"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (List<String> group : groups) {
            if (sb.length() > 0) sb.append("\n\n");
            for (String path : group) sb.append(path).append('\n');
        }
        log("duplicate files:\n" + sb);
        final String message = sb.toString().trim();
        runOnUiThread(() -> dialog("Duplicates", message, null, null, null, "Close"));
    }

    /** Deletes only one named userdata file (used by slot delete). */
    private void deleteUserdataFile(String name) throws Exception {
        if (name == null || name.isEmpty()) return;
        String f = S + "/userdata/" + name + ".img";
        if (Busybox.ensure(this, this::log)) {
            String bb = busyboxCmd();
            Root.run("for b in /sys/block/loop*/loop/backing_file; do case \"$(cat $b 2>/dev/null)\" in *"
                    + f + "*) " + bb + " losetup -d /dev/block/$(basename $(dirname $(dirname $b)));; esac; done");
        }
        Root.run("rm -f '" + f + "'");
    }

    private void importBackup(Uri uri) throws Exception {
        String name = displayName(uri).replaceAll("[^A-Za-z0-9._-]", "_");
        if (!name.endsWith(".tgz") && !name.endsWith(".tar.gz")) name = name + ".tgz";
        Root.run("mkdir -p " + S + "/backups");
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot read the selected backup");
            Root.pipeTo(in, S + "/backups/" + name);
        }
        log("imported backup " + name);
    }

    private boolean guestRunningOrMounted() {
        return !Root.run("pidof zygote_exec").isEmpty()
                || !Root.run("grep -c " + S + "/data /proc/mounts").trim().equals("0");
    }

    private void renderStorage(long free, List<Storage.Item> imgs, List<Storage.Item> uds,
                               List<Storage.Item> backups, String usage) {
        if (storageSummary != null) {
            StringBuilder text = new StringBuilder(L.f("Free in the image store: %s",
                    free < 0 ? L.t("unknown") : Names.humanBytes(free)));
            if (!usage.isEmpty()) text.append('\n').append(usage);
            text.append('\n').append(L.f(imgs.size() == 1 ? "%d image" : "%d images", imgs.size()))
                    .append(" · ").append(L.f("%d userdata", uds.size()))
                    .append(" · ").append(L.f(backups.size() == 1 ? "%d backup" : "%d backups", backups.size()));
            setText(storageSummary, text.toString());
        }
        if (imageManager != null) {
            imageManager.removeAllViews();
            if (imgs.isEmpty()) imageManager.addView(m.body("No system images yet."));
            for (Storage.Item it : imgs) {
                imageManager.addView(managerRow(it.name, Names.humanBytes(it.size) + " · " + modified(it.modified),
                        new String[] {"Use", "Delete"}, new Runnable[] {
                            () -> { prefs.edit().putString("image", it.name).apply(); imagePick.select(it.name); refresh(); },
                            () -> confirm(L.f("Delete image '%s'? Boot profiles that use it will need another image.", it.name),
                                    () -> task("delete image", () -> { removeNamed("images", it.name, ".raw"); refresh(); }))
                        }), lp(-1, -2, 6));
            }
        }
        if (udataManager != null) {
            udataManager.removeAllViews();
            if (uds.isEmpty()) udataManager.addView(m.body("No userdata partitions yet."));
            for (Storage.Item it : uds) {
                udataManager.addView(managerRow(it.name, Names.humanBytes(it.size) + " · " + modified(it.modified),
                        new String[] {"Use", "Backup", "Resize", "Delete"}, new Runnable[] {
                            () -> { prefs.edit().putString("udata", it.name).apply(); udPick.select(it.name); refresh(); },
                            () -> confirm(L.f("Back up userdata '%s'? This can take a few minutes.", it.name),
                                    () -> task("backup userdata", () -> backupUserdata(it.name))),
                            () -> askGrowGb(it.name),
                            () -> confirm(L.f("Delete userdata '%s'? All apps and accounts in it are erased.", it.name),
                                    () -> task("delete userdata", () -> { doDeleteUserdata(it.name); refresh(); }))
                        }), lp(-1, -2, 6));
            }
        }
        if (backupManager != null) {
            backupManager.removeAllViews();
            List<String> names = new ArrayList<>();
            for (Storage.Item it : backups) names.add(it.name);
            if (backupPick != null) backupPick.set(names, backupPick.get());
            if (backups.isEmpty()) backupManager.addView(m.body("No backups yet."));
            for (Storage.Item it : backups) {
                backupManager.addView(managerRow(it.name, Names.humanBytes(it.size) + " · " + modified(it.modified),
                        new String[] {"Restore", "Verify backup", "Delete"}, new Runnable[] {
                            () -> confirm(L.f("Restore '%s' over the selected userdata?", it.name),
                                    () -> task("restore userdata", () -> restoreUserdata(it.name))),
                            () -> task("verify backup", () -> verifyBackup(it.name)),
                            () -> confirm(L.f("Delete backup '%s'?", it.name),
                                    () -> task("delete backup", () -> { deleteBackup(it.name); refresh(); }))
                        }), lp(-1, -2, 6));
            }
        }
    }

    private LinearLayout managerRow(String title, String sub, String[] labels, Runnable[] actions) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, m.dp(10), 0, m.dp(10));
        LinearLayout col = vertical();
        col.addView(m.text(title, 15, m.onSurface, 650));
        TextView d = m.body(sub);
        d.setTextSize(12);
        col.addView(d, lp(-1, -2, 2));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        Widgets.Flow flow = new Widgets.Flow(this, m.dp(6));
        for (int i = 0; i < labels.length; i++) {
            final Runnable action = actions[i];
            int style = "Delete".equals(labels[i]) ? Widgets.DANGER : ("Use".equals(labels[i]) ? Widgets.TONAL : Widgets.TEXT);
            flow.addView(btn(labels[i], style, null, v -> action.run()), new ViewGroupLP(m.dp(36)));
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = m.dp(8);
        row.addView(flow, p);
        return row;
    }

    private static String modified(long seconds) {
        if (seconds <= 0) return "unknown date";
        return android.text.format.DateFormat.format("MMM d, HH:mm", seconds * 1000L).toString();
    }

    // ------------------------------------------------------------------ guest UI

    private static final class GuestApp {
        final String label, pkg;
        final int uid;
        final boolean system;
        GuestApp(String label, String pkg, int uid, boolean system) {
            this.label = label;
            this.pkg = pkg;
            this.uid = uid;
            this.system = system;
        }
    }

    private void buildGuestUi() {
        Window w = getWindow();
        w.setStatusBarColor(m.surface);
        w.setNavigationBarColor(m.miuix ? m.surface : m.container);
        int f = w.getDecorView().getSystemUiVisibility();
        if (!m.dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else f &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.getDecorView().setSystemUiVisibility(f);

        LinearLayout root = vertical();
        root.setBackgroundColor(m.surface);
        root.setLayoutDirection(L.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        FrameLayout pages = new FrameLayout(this);
        View[] built = {buildGuestHomePage(), buildGuestRootPage(), buildGuestSettingsPage()};
        for (int i = 0; i < GUEST_PAGES; i++) {
            guestScrolls[i] = new ScrollView(this);
            guestScrolls[i].setVerticalScrollBarEnabled(false);
            guestScrolls[i].addView(built[i]);
            guestScrolls[i].setVisibility(View.GONE);
            pages.addView(guestScrolls[i], new FrameLayout.LayoutParams(-1, -1));
        }
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        guestNav = new Widgets.NavBar(m, new String[] {"Guest", "Root", "Settings"},
                new int[] {Icon.POWER, Icon.TUNE, Icon.SETTINGS}, i -> showGuestPage(i, true));
        root.addView(guestNav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        showGuestPage(prefs.getInt("guestPage", 0), false);
    }

    private void showGuestPage(int i, boolean animate) {
        if (i == guestPage) return;
        if (guestPage >= 0 && guestScrolls[guestPage] != null) guestScrollPos[guestPage] = guestScrolls[guestPage].getScrollY();
        int old = guestPage;
        guestPage = i;
        prefs.edit().putInt("guestPage", i).apply();
        guestNav.select(i, false);
        for (int k = 0; k < GUEST_PAGES; k++) {
            ScrollView s = guestScrolls[k];
            s.animate().cancel();
            if (k == i) {
                s.setVisibility(View.VISIBLE);
                s.post(() -> s.scrollTo(0, guestScrollPos[i]));
                if (animate && old >= 0) {
                    s.setAlpha(0f);
                    s.setTranslationX(m.dp(i > old ? 28 : -28));
                    s.animate().alpha(1f).translationX(0).setDuration(260)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                } else {
                    s.setAlpha(1f);
                    s.setTranslationX(0);
                }
            } else if (k == old && animate) {
                final int kk = k;
                s.animate().alpha(0f).setDuration(120).withEndAction(() -> { if (guestPage != kk) s.setVisibility(View.GONE); }).start();
            } else {
                s.setVisibility(View.GONE);
            }
        }
    }

    private View buildGuestHomePage() {
        LinearLayout c = pageBox();
        header(c, "GSIBOOT GUEST", "Guest session", "This copy of GsiBoot runs inside the guest Android.");

        LinearLayout hero = card(m.primaryContainer, 36, 24);
        TextView chip = m.text("RUNNING", 11, m.onPrimaryContainer, 800);
        chip.setLetterSpacing(0.14f);
        chip.setPadding(m.dp(12), m.dp(6), m.dp(12), m.dp(6));
        chip.setBackground(m.shape(M3.alpha(m.onPrimaryContainer, 0.12f), 14));
        hero.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        guestStatus = m.text("Guest is running", 28, m.onPrimaryContainer, 800);
        hero.addView(guestStatus, lp(-1, -2, 14));
        TextView sub = m.text("Use Return to host when you are done. The host Android comes back in place; "
                + "nothing is flashed and the guest keeps its data.", 14, m.onPrimaryContainer, 450);
        hero.addView(sub, lp(-1, -2, 6));
        c.addView(hero, lp(-1, -2, 22));

        MorphButton back = btn("Return to host", Widgets.FILLED, new Icon(Icon.HOME, 0),
                v -> task("return to host", this::doGuestReturn));
        back.setTextSize(18);
        c.addView(back, lp(-1, m.dp(72), 14));
        c.addView(m.body("The guest's GsiBoot app has a small root daemon so it can return to the host, "
                + "run diagnostics, and let you grant root to guest apps."), lp(-1, -2, 8));

        c.addView(section("This session"), lp(-2, -2, 26));
        LinearLayout info = card(m.containerLow, 24, 18);
        info.addView(switchRow("Root control", "Choose which guest apps may use su", null, () -> showGuestPage(1, true)));
        info.addView(switchRow("App theme", (m.miuix ? "MiuiX" : "Material 3")
                + " · choose Material 3 or MiuiX", null, () -> showThemeChooser()), lp(-1, -2, 14));
        c.addView(info, lp(-1, -2, 10));

        c.addView(section("Session log"), lp(-2, -2, 26));
        Widgets.Flow actions = new Widgets.Flow(this, m.dp(8));
        actions.addView(btn("Root daemon log", Widgets.TEXT, null, v -> showGuestRootLog()), new ViewGroupLP(m.dp(40)));
        actions.addView(btn("Test root", Widgets.TEXT, null, v -> task("root test", this::doGuestRootTest)), new ViewGroupLP(m.dp(40)));
        c.addView(actions, lp(-1, -2, 6));
        return c;
    }

    /** A switch-like row that opens a page instead of toggling. */
    private LinearLayout switchRow(String title, String sub, M3Switch ignored, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        LinearLayout col = vertical();
        col.addView(m.text(title, 16, m.onSurface, 600));
        if (sub != null) col.addView(m.body(sub), lp(-1, -2, 2));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Widgets.iconView(m, Icon.CHEVRON, m.onSurfaceVariant, 24));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private View buildGuestRootPage() {
        LinearLayout c = pageBox();
        header(c, "ROOT", "Guest root", "GsiBoot's root daemon runs inside the guest. Grant root only to apps you trust.");

        LinearLayout st = card(m.containerLow, 24, 18);
        guestRootStatus = m.body("Checking the root daemon…");
        st.addView(guestRootStatus);
        guestRootHint = m.body("The daemon runs as root with u:r:kernel:s0. The host setting chooses whether "
                + "SELinux stays permissive or switches to enforcing after the daemon is ready.");
        guestRootHint.setTextSize(12);
        st.addView(guestRootHint, lp(-1, -2, 8));
        Widgets.Flow row = new Widgets.Flow(this, m.dp(8));
        row.addView(btn("Test root", Widgets.TONAL, null, v -> task("root test", this::doGuestRootTest)), new ViewGroupLP(m.dp(46)));
        row.addView(btn("Refresh apps", Widgets.TEXT, null, v -> loadGuestApps()), new ViewGroupLP(m.dp(46)));
        row.addView(btn("Root log", Widgets.TEXT, null, v -> showGuestRootLog()), new ViewGroupLP(m.dp(46)));
        st.addView(row, lp(-1, -2, 14));
        c.addView(st, lp(-1, -2, 12));

        c.addView(section("Grant root to apps"), lp(-2, -2, 26));
        LinearLayout apps = card(m.containerLow, 24, 14);
        guestShowSystem = new M3Switch(m);
        guestShowSystem.setListener((s, on) -> loadGuestApps());
        apps.addView(switchRow("Show system apps", "Most root apps are installed by the user", guestShowSystem), lp(-1, -2, 6));
        guestApps = vertical();
        apps.addView(guestApps, lp(-1, -2, 8));
        Widgets.Flow ar = new Widgets.Flow(this, m.dp(8));
        ar.addView(btn("Revoke all", Widgets.DANGER, null, v -> confirm(
                "Remove root from every guest app? GsiBoot itself keeps access to the daemon.",
                () -> task("revoke root", () -> revokeAllGuestRoot()))), new ViewGroupLP(m.dp(46)));
        apps.addView(ar, lp(-1, -2, 8));
        c.addView(apps, lp(-1, -2, 10));

        c.addView(section("Pending requests"), lp(-2, -2, 26));
        LinearLayout reqCard = card(m.containerLow, 24, 14);
        guestRequests = vertical();
        reqCard.addView(guestRequests, lp(-1, -2, 4));
        Widgets.Flow reqRow = new Widgets.Flow(this, m.dp(8));
        reqRow.addView(btn("Refresh", Widgets.TONAL, null, v -> loadGuestApps()), new ViewGroupLP(m.dp(42)));
        reqRow.addView(btn("Clear", Widgets.TEXT, null, v -> task("clear requests", () -> {
            Root.run(": > " + GuestRoot.REQUESTS + "; chmod 666 " + GuestRoot.REQUESTS + " 2>/dev/null");
            log("pending root requests cleared");
            loadGuestApps();
        })), new ViewGroupLP(m.dp(42)));
        reqCard.addView(reqRow, lp(-1, -2, 8));
        c.addView(reqCard, lp(-1, -2, 10));

        c.addView(section("Audit log"), lp(-2, -2, 26));
        LinearLayout auditCard = card(m.containerLow, 24, 14);
        guestAudit = vertical();
        auditCard.addView(guestAudit, lp(-1, -2, 4));
        Widgets.Flow auRow = new Widgets.Flow(this, m.dp(8));
        auRow.addView(btn("Refresh", Widgets.TONAL, null, v -> loadGuestApps()), new ViewGroupLP(m.dp(42)));
        auRow.addView(btn("Clear", Widgets.TEXT, null, v -> task("clear audit", () -> {
            Root.run(": > " + GuestRoot.AUDIT + "; chmod 666 " + GuestRoot.AUDIT + " 2>/dev/null");
            log("guest root audit cleared");
            loadGuestApps();
        })), new ViewGroupLP(m.dp(42)));
        auditCard.addView(auRow, lp(-1, -2, 8));
        c.addView(auditCard, lp(-1, -2, 10));

        c.addView(section("Denials"), lp(-2, -2, 26));
        LinearLayout denialCard = card(m.containerLow, 24, 14);
        guestDenials = vertical();
        denialCard.addView(guestDenials, lp(-1, -2, 4));
        Widgets.Flow deRow = new Widgets.Flow(this, m.dp(8));
        deRow.addView(btn("Refresh", Widgets.TONAL, null, v -> loadGuestApps()), new ViewGroupLP(m.dp(42)));
        deRow.addView(btn("Clear", Widgets.TEXT, null, v -> task("clear denials", () -> {
            Root.run(": > " + GuestRoot.DENIALS + "; chmod 666 " + GuestRoot.DENIALS + " 2>/dev/null");
            log("guest root denials cleared");
            loadGuestApps();
        })), new ViewGroupLP(m.dp(42)));
        denialCard.addView(deRow, lp(-1, -2, 8));
        c.addView(denialCard, lp(-1, -2, 10));
        loadGuestApps();
        return c;
    }

    private View buildGuestSettingsPage() {
        LinearLayout c = pageBox();
        header(c, "SETUP", "Settings", "Appearance and information for the guest copy of GsiBoot.");

        c.addView(section("Appearance"), lp(-2, -2, 24));
        LinearLayout ap = card(m.containerLow, 24, 18);
        ap.addView(switchRow("App theme", (m.miuix ? "MiuiX" : "Material 3")
                + " · Material 3 uses wallpaper colours, MiuiX the HyperOS blue accent",
                null, this::showThemeChooser));
        c.addView(ap, lp(-1, -2, 10));
        c.addView(languageCard(), lp(-1, -2, 0));

        c.addView(section("About"), lp(-2, -2, 26));
        LinearLayout ab = card(m.containerLow, 24, 18);
        ab.addView(m.body(L.f("Installed version: %s", Diagnostics.version(this))));
        ab.addView(m.body(L.f("Device: %s\nAndroid: %s (SDK %d)",
                Build.MANUFACTURER + " " + Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)),
                lp(-1, -2, 8));
        ab.addView(m.body("Root daemon socket: /data/local/tmp/gsiboot-rootd.sock\n"
                + "Allowlist: /data/local/tmp/gsiboot-rootd.allow\n"
                + "Requests: /data/local/tmp/gsiboot-rootd.requests\n"
                + "Audit: /data/local/tmp/gsiboot-rootd.audit\n"
                + "Denials: /data/local/tmp/gsiboot-rootd.denials"), lp(-1, -2, 8));
        ab.addView(btn("Return to host", Widgets.TONAL, new Icon(Icon.HOME, 0),
                v -> task("return to host", this::doGuestReturn)), lp(-1, m.dp(48), 14));
        c.addView(ab, lp(-1, -2, 10));
        return c;
    }

    private void guestRefresh() {
        new Thread(() -> {
            final boolean root = Root.available();
            final String backend = root ? Root.shortBackend() : "none";
            final String se = Root.run("getenforce").trim();
            final boolean socket = Root.tempRootAlive();
            final String logTail = Root.run("tail -n 3 /data/local/tmp/gsiboot-rootd.log 2>/dev/null").trim();
            runOnUiThread(() -> {
                if (guestStatus != null) {
                    setText(guestStatus, root ? "Guest is running" : "Root daemon is not ready");
                }
                if (guestRootStatus != null) {
                    String status = L.f("Root backend: %s", backend)
                            + "\n" + L.f("SELinux: %s", se.isEmpty() ? L.t("unknown") : se)
                            + "\n" + L.f("Daemon socket: %s", socket ? L.t("answering") : L.t("not answering"))
                            + (logTail.isEmpty() ? "" : "\n" + logTail);
                    setText(guestRootStatus, status);
                }
            });
        }).start();
    }

    private void doGuestReturn() {
        log("asking the guest root daemon to return to the host…");
        // The host's stage is not mounted in the guest any more (gsi_inner detaches the old
        // root). pid 1 is the host init, so enter its mount namespace and run the host copy
        // of gsi_return.sh through /proc/1/root.
        String out = Root.run("BB=/system/xbin/busybox; [ -x $BB ] || BB=busybox; "
                + "$BB nsenter -t 1 -m -- /system/bin/sh /proc/1/root" + S + "/gsi_return.sh 2>&1");
        log(out);
        toast("Return requested. If the screen stays black, hold power to reboot.");
    }

    private void doGuestRootTest() {
        String out = Root.run("id; getenforce; cat /proc/self/attr/current 2>/dev/null; "
                + "head -n 5 /data/local/tmp/gsiboot-rootd.log 2>/dev/null");
        log(out);
        runOnUiThread(() -> {
            if (guestRootStatus != null) setText(guestRootStatus, out);
        });
    }

    private void showGuestRootLog() {
        String text = Root.run("tail -n 100 /data/local/tmp/gsiboot-rootd.log 2>/dev/null");
        if (text.isEmpty()) text = "The root daemon has not written a log yet.";
        dialog("Guest root daemon", text, null, null, null, "Close");
    }

    private void loadGuestApps() {
        if (guestApps == null || guestAppsLoading) return;
        guestAppsLoading = true;
        final boolean showSystem = guestShowSystem != null && guestShowSystem.isChecked();
        final long now = System.currentTimeMillis() / 1000L;
        new Thread(() -> {
            List<GuestApp> rows = new ArrayList<>();
            java.util.Map<Integer, GuestRoot.Grant> allowed = new HashMap<>();
            List<GuestRoot.Request> requests = new ArrayList<>();
            List<String> audit = new ArrayList<>();
            List<String> denials = new ArrayList<>();
            try {
                String allowText = Root.run("cat " + GuestRoot.ALLOW + " 2>/dev/null");
                for (GuestRoot.Grant g : GuestRoot.parseAllow(allowText, now)) {
                    if (!g.pkg.isEmpty() || g.uid > 0) allowed.put(g.uid, g);
                }
                requests = GuestRoot.parseRequests(Root.run("cat " + GuestRoot.REQUESTS + " 2>/dev/null"));
                audit = GuestRoot.parseAudit(Root.run("cat " + GuestRoot.AUDIT + " 2>/dev/null"));
                denials = GuestRoot.parseDenials(Root.run("cat " + GuestRoot.DENIALS + " 2>/dev/null"));
                PackageManager pm = getPackageManager();
                for (PackageInfo pi : pm.getInstalledPackages(0)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null) continue;
                    boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    if (system && !showSystem) continue;
                    String label;
                    try { label = pm.getApplicationLabel(ai).toString(); }
                    catch (Exception e) { label = pi.packageName; }
                    rows.add(new GuestApp(label, pi.packageName, ai.uid, system));
                }
                rows.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
            } catch (Exception e) {
                log("could not list apps: " + e);
            }
            final List<GuestApp> found = rows;
            final java.util.Map<Integer, GuestRoot.Grant> granted = allowed;
            final List<GuestRoot.Request> reqs = requests;
            final List<String> aud = audit;
            final List<String> den = denials;
            runOnUiThread(() -> {
                guestAppsLoading = false;
                renderGuestApps(found, granted, now);
                renderGuestRootExtras(reqs, aud, den);
                guestRefresh();
            });
        }).start();
    }

    private void renderGuestApps(List<GuestApp> rows, java.util.Map<Integer, GuestRoot.Grant> allowed, long now) {
        if (guestApps == null) return;
        guestApps.removeAllViews();
        if (rows.isEmpty()) {
            guestApps.addView(m.body("No apps match this filter."));
            return;
        }
        for (GuestApp app : rows) {
            GuestRoot.Grant g = allowed.get(app.uid);
            boolean active = g != null && g.active(now);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, m.dp(10), 0, m.dp(10));
            LinearLayout col = vertical();
            col.addView(m.text(app.label, 15, m.onSurface, 650));
            String detail = app.pkg + " · uid " + app.uid + (app.system ? " · " + L.t("system") : "");
            if (active) {
                detail += " · " + L.t("Granted until") + " " + L.t(GuestRoot.expiryLabel(g.expires, now));
            } else if (g != null) {
                detail += " · " + L.t("Expired");
            }
            col.addView(m.body(detail), lp(-1, -2, 2));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            M3Switch sw = new M3Switch(m);
            sw.setChecked(active);
            sw.setListener((s, on) -> {
                if (on) requestGuestRoot(app);
                else task("revoke root", () -> {
                    setGuestAppRoot(app.uid, app.pkg, null);
                    loadGuestApps();
                });
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = m.dp(12);
            row.addView(sw, p);
            guestApps.addView(row);
        }
    }

    private void renderGuestRootExtras(List<GuestRoot.Request> requests, List<String> audit, List<String> denials) {
        if (guestRequests != null) {
            guestRequests.removeAllViews();
            if (requests.isEmpty()) {
                guestRequests.addView(m.body("No pending requests"));
            } else {
                int start = Math.max(0, requests.size() - 20);
                for (int i = requests.size() - 1; i >= start; i--) {
                    final GuestRoot.Request r = requests.get(i);
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, m.dp(6), 0, m.dp(6));
                    String who = labelForUid(r.uid);
                    String when = android.text.format.DateFormat.format("MMM d, HH:mm", r.time * 1000L).toString();
                    LinearLayout col = vertical();
                    col.addView(m.text(who.isEmpty() ? "uid " + r.uid : who, 14, m.onSurface, 650));
                    col.addView(m.body(when + " · uid " + r.uid + " · pid " + r.pid), lp(-1, -2, 2));
                    row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                    Widgets.Flow rf = new Widgets.Flow(this, m.dp(6));
                    rf.addView(btn("Allow", Widgets.TONAL, null, v -> promptGuestRequest(r)),
                            new ViewGroupLP(m.dp(34)));
                    rf.addView(btn("Deny", Widgets.TEXT, null, v -> task("deny request", () -> {
                        denyGuestRequest(r);
                        loadGuestApps();
                    })), new ViewGroupLP(m.dp(34)));
                    row.addView(rf);
                    guestRequests.addView(row);
                }
            }
        }
        if (guestAudit != null) {
            guestAudit.removeAllViews();
            if (audit.isEmpty()) {
                guestAudit.addView(m.body("No audit entries yet"));
            } else {
                int start = Math.max(0, audit.size() - 60);
                for (int i = audit.size() - 1; i >= start; i--) {
                    guestAudit.addView(m.body(audit.get(i)), lp(-1, -2, 3));
                }
            }
        }
        if (guestDenials != null) {
            guestDenials.removeAllViews();
            if (denials.isEmpty()) {
                guestDenials.addView(m.body("No denials recorded"));
            } else {
                int start = Math.max(0, denials.size() - 40);
                for (int i = denials.size() - 1; i >= start; i--) {
                    guestDenials.addView(m.body(denials.get(i)), lp(-1, -2, 3));
                }
            }
        }
    }

    private String labelForUid(int uid) {
        try {
            PackageManager pm = getPackageManager();
            String[] pkgs = pm.getPackagesForUid(uid);
            if (pkgs != null && pkgs.length > 0) {
                try { return pm.getApplicationLabel(pm.getApplicationInfo(pkgs[0], 0)).toString(); }
                catch (Exception e) { return pkgs[0]; }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private String pkgForUid(int uid) {
        try {
            String[] pkgs = getPackageManager().getPackagesForUid(uid);
            if (pkgs != null && pkgs.length > 0) return pkgs[0];
        } catch (Exception ignored) {
        }
        return "";
    }

    /** A rejected peer is recorded by rootd; approving it adds an allowlist grant. */
    private void promptGuestRequest(final GuestRoot.Request r) {
        final String[] labels = {"Forever", "1 hour", "24 hours", "7 days", "30 days"};
        LinearLayout box = vertical();
        final boolean[] chosen = {false};
        final Dialog[] dlg = new Dialog[1];
        for (final String label : labels) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(m.text(label, 16, m.onSurface, 600), new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                chosen[0] = true;
                if (dlg[0] != null) dlg[0].dismiss();
                task("approve request", () -> {
                    approveGuestRequest(r, label);
                    loadGuestApps();
                });
            });
            box.addView(row, lp(-1, m.dp(44), 4));
        }
        String who = labelForUid(r.uid);
        dlg[0] = dialog("Allow root request?", (who.isEmpty() ? "uid " + r.uid : who) + " · pid " + r.pid,
                box, null, null, "Cancel");
    }

    private void approveGuestRequest(GuestRoot.Request r, String label) throws Exception {
        setGuestAppRoot(r.uid, pkgForUid(r.uid), label);
        String current = Root.run("cat " + GuestRoot.REQUESTS + " 2>/dev/null");
        String updated = GuestRoot.removeRequestsUid(current, r.uid);
        Root.pipeTo(new ByteArrayInputStream(updated.getBytes(StandardCharsets.UTF_8)), GuestRoot.REQUESTS);
        Root.run("chmod 666 " + GuestRoot.REQUESTS + " 2>/dev/null");
        log("approved root request from uid " + r.uid + " (" + label + ")");
    }

    private void denyGuestRequest(GuestRoot.Request r) throws Exception {
        String current = Root.run("cat " + GuestRoot.REQUESTS + " 2>/dev/null");
        String updated = GuestRoot.removeRequest(current, r.time, r.uid, r.pid);
        Root.pipeTo(new ByteArrayInputStream(updated.getBytes(StandardCharsets.UTF_8)), GuestRoot.REQUESTS);
        Root.run("chmod 666 " + GuestRoot.REQUESTS + " 2>/dev/null");
        log("denied root request from uid " + r.uid);
    }

    private void requestGuestRoot(final GuestApp app) {
        final String[] labels = {"Forever", "1 hour", "24 hours", "7 days", "30 days"};
        LinearLayout box = vertical();
        final boolean[] chosen = {false};
        final Dialog[] dlg = new Dialog[1];
        for (final String label : labels) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(m.text(label, 16, m.onSurface, 600), new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                chosen[0] = true;
                if (dlg[0] != null) dlg[0].dismiss();
                task("grant root", () -> {
                    setGuestAppRoot(app.uid, app.pkg, label);
                    loadGuestApps();
                });
            });
            box.addView(row, lp(-1, m.dp(44), 4));
        }
        dlg[0] = dialog("Grant root for how long?", app.label, box, null, null, "Cancel");
        dlg[0].setOnDismissListener(d -> {
            if (!chosen[0]) loadGuestApps();
        });
    }

    /** label null revokes the grant; otherwise writes uid package expiry to the allowlist. */
    private void setGuestAppRoot(int uid, String pkg, String label) throws Exception {
        String current = Root.run("cat " + GuestRoot.ALLOW + " 2>/dev/null");
        String updated;
        if (label == null) {
            updated = GuestRoot.removeGrant(current, uid);
        } else {
            long now = System.currentTimeMillis() / 1000L;
            GuestRoot.Grant g = new GuestRoot.Grant();
            g.uid = uid;
            g.pkg = pkg;
            g.expires = GuestRoot.expiryFor(label, now);
            updated = GuestRoot.putGrant(current, g);
        }
        Root.pipeTo(new ByteArrayInputStream(updated.getBytes(StandardCharsets.UTF_8)), GuestRoot.ALLOW);
        Root.run("chmod 600 " + GuestRoot.ALLOW);
        if (label == null) log("revoked root from " + pkg);
        else log("granted root to " + pkg + " (" + label + ")");
    }

    private void revokeAllGuestRoot() {
        Root.run("rm -f /data/local/tmp/gsiboot-rootd.allow; "
                + "touch /data/local/tmp/gsiboot-rootd.allow; chmod 600 /data/local/tmp/gsiboot-rootd.allow");
        log("all guest app root grants revoked");
        loadGuestApps();
    }

    // ------------------------------------------------------------------ tasks, log, settings

    private void log(String s) {
        final String line = L.t(s);
        synchronized (history) {
            history.append(line).append('\n');
            if (history.length() > 600_000) history.delete(0, history.length() - 400_000);
        }
        runOnUiThread(() -> {
            if (logView == null) return;
            logView.append(line + "\n");
            if (logScroll != null) logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void flushLog() {
        if (logFile == null) return;
        try (FileOutputStream out = new FileOutputStream(logFile, false)) {
            synchronized (history) {
                out.write(history.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private void shareLog() {
        task("share log", () -> {
            String text = Diagnostics.shareText(this, history.toString());
            runOnUiThread(() -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain");
                send.putExtra(Intent.EXTRA_SUBJECT, "GsiBoot diagnostics");
                send.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(send, "Share GsiBoot log"));
            });
        });
    }

    private void exportDiagnostics() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "gsiboot-diagnostics.zip");
        startActivityForResult(i, PICK_DIAGNOSTICS);
    }

    private void exportDiagnostics(Uri uri) throws Exception {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
            if (out == null) throw new IOException("cannot open the destination");
            Diagnostics.writeZip(this, out, history.toString());
        }
    }

    private void doPrebootCheck() {
        if (busy) { toast("Wait for the current task"); return; }
        task("preflight", () -> {
            List<Preboot.Check> checks = Preboot.run(this);
            runOnUiThread(() -> showPreboot(checks));
        });
    }

    private void showPreboot(List<Preboot.Check> checks) {
        LinearLayout box = vertical();
        boolean blocked = false;
        for (Preboot.Check check : checks) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView mark = m.text(check.ok ? "✓" : (check.fatal ? "✕" : "!"), 18,
                    check.ok ? m.primary : m.error, 800);
            mark.setGravity(Gravity.CENTER);
            mark.setMinWidth(m.dp(28));
            row.addView(mark);
            LinearLayout col = vertical();
            col.addView(m.text(check.name, 15, m.onSurface, 650));
            col.addView(m.body(check.detail), lp(-1, -2, 2));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row, lp(-1, -2, 10));
            if (!check.ok && check.fatal) blocked = true;
        }
        box.addView(m.body(blocked
                ? "Fatal items must be fixed before the guest can start. You can still try if you know the image is fine."
                : "The guest stops the current Android UI. Holding power always reboots the phone; nothing is flashed."),
                lp(-1, -2, 14));
        dialog(blocked ? "Checks need attention" : "Ready to boot", null, box,
                blocked ? "Boot anyway" : "Boot guest",
                () -> task("boot", this::doBoot), "Cancel");
    }

    private void verifyImage(String name) throws Exception {
        if (name == null || name.isEmpty()) { log("no image selected"); return; }
        String path = S + "/images/" + name + ".raw";
        if (!Root.run("[ -f '" + path + "' ] && echo yes").contains("yes")) {
            log("image not found: " + name);
            return;
        }
        String fs = ImageMeta.fs(this, name);
        if (fs.isEmpty()) fs = ImageMeta.detect(path);
        if (fs.isEmpty()) {
            log("could not identify the filesystem of " + name);
            return;
        }
        log(name + ": " + fs.toUpperCase(java.util.Locale.US));
        if ("ext4".equals(fs)) {
            if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable"); return; }
            log(Root.run("if command -v e2fsck >/dev/null 2>&1; then e2fsck -fn '" + path + "' 2>&1; "
                    + "elif command -v fsck.ext4 >/dev/null 2>&1; then fsck.ext4 -fn '" + path + "' 2>&1; "
                    + "else " + busyboxCmd() + " e2fsck -fn '" + path + "' 2>&1; fi | tail -n 12"));
        } else {
            String out = Root.run("command -v fsck.erofs >/dev/null 2>&1 && "
                    + "fsck.erofs -n '" + path + "' 2>&1 | tail -n 12 || echo 'fsck.erofs is not available on this ROM'");
            log(out);
        }
        String sizeText = Root.run("stat -c %s '" + path + "' 2>/dev/null").trim();
        long size = 0;
        try { size = Long.parseLong(sizeText); } catch (Exception ignored) {}
        ImageMeta.store(this, name, fs, size, false);
        log("metadata updated");
        runOnUiThread(this::refresh);
    }

    private void checkForUpdates() throws Exception {
        String message = Update.check(this);
        log(message);
        runOnUiThread(() -> dialog("Updates", message, null, "Releases",
                () -> openUrl(Update.releasesUrl()), "Close"));
    }

    private void maybeOnboard() {
        if (!prefs.getBoolean("onboarded", false)) showOnboarding(0);
    }

    /** Small first-run guide; each step points at the page that does the work. */
    private void showOnboarding(int step) {
        if (step == 0) prefs.edit().putBoolean("onboarded", true).apply();
        final String[][] steps = {
            {"Welcome to GsiBoot", "Run a GSI beside your installed Android without flashing anything. "
                + "GsiBoot uses a real system image, a private userdata file, and returns to the host when you are done."},
            {"1. Root", "Choose a root method in Settings. Automatic uses the bundled LSPrivilege temporary root when "
                + "your kernel is supported, then falls back to su. Magisk, KernelSU and APatch all work through su."},
            {"2. BusyBox", "Download the static BusyBox in Settings. It supplies losetup, nsenter, mke2fs and other "
                + "applets the guest scripts need when no root manager provides one."},
            {"3. System image", "Pick a GSI in the Catalog or upload an .img, .xz, .gz, .zip, .tar or .7z file in Library. "
                + "GsiBoot extracts the image and expands sparse images automatically."},
            {"4. Userdata", "Create a private userdata partition in Library. The guest keeps its apps and accounts there; "
                + "your phone's real data is never touched."},
            {"5. Boot", "Open Boot and tap Boot guest. A pre-boot checklist verifies root, the image, userdata, BusyBox, "
                + "storage and battery first. Nothing is flashed, and a reboot always restores the host."}
        };
        if (step >= steps.length) {
            prefs.edit().putBoolean("onboarded", true).apply();
            return;
        }
        final int next = step + 1;
        String ok = step == steps.length - 1 ? "Finish" : "Next";
        dialog(L.f("Setup %d of %d", step + 1, steps.length), steps[step][1], null, ok, () -> {
            if (step == 1 || step == 2) showPage(4, true);
            else if (step == 3) showPage(2, true);
            else if (step == 4) showPage(1, true);
            else if (step == 5) showPage(0, true);
            if (next >= steps.length) prefs.edit().putBoolean("onboarded", true).apply();
            else showOnboarding(next);
        }, "Skip");
        if (step == steps.length - 1) prefs.edit().putBoolean("onboarded", true).apply();
    }

    /** Runs on a worker thread; only one at a time. */
    private void task(String name, ThrowingRunnable r) {
        if (busy) { log("busy, wait for the current task"); return; }
        busy = true;
        setBusyUi(true);
        saveSettings();
        new Thread(() -> {
            try { r.run(); }
            catch (Throwable t) { log(name + " failed: " + t); }
            finally { busy = false; runOnUiThread(() -> { setBusyUi(false); if (guest) guestRefresh(); else refresh(); }); }
        }).start();
    }

    private void setBusyUi(boolean on) {
        runOnUiThread(() -> {
            if (wavy != null) wavy.setVisibility(on ? View.VISIBLE : View.GONE);
            if (cookie != null) cookie.setSpinning(on || cookieRunning);
            float a = on ? 0.55f : 1f;
            if (bootBtn != null) bootBtn.setAlpha(a);
            if (returnBtn != null) returnBtn.setAlpha(a);
            if (setupBtn != null) setupBtn.setAlpha(a);
            if (tempBtn != null) tempBtn.setAlpha(a);
        });
    }

    private interface ThrowingRunnable { void run() throws Exception; }

    private boolean cookieRunning;

    private void saveSettings() {
        if (guest || sizeGb == null || timeoutSec == null || shareMedia == null) return;
        int gb = parse(sizeGb, 16), to = parse(timeoutSec, 300);
        prefs.edit().putInt("sizeGb", gb).putInt("timeout", to)
            .putBoolean("shareMedia", shareMedia.isChecked())
            .putBoolean("permissive", permissive.isChecked())
            .putString("overlays", selectedFixes()).apply();
    }

    @Override protected void onPause() {
        if (!guest) saveSettings();
        if (guest && guestPage >= 0) prefs.edit().putInt("guestPage", guestPage).apply();
        if (!guest && page >= 0 && page < scrolls.length && scrolls[page] != null) scrollPos[page] = scrolls[page].getScrollY();
        flushLog();
        super.onPause();
    }

    private static int parse(EditText e, int def) {
        try { return Math.max(1, Integer.parseInt(e.getText().toString().trim())); }
        catch (NumberFormatException ex) { return def; }
    }

    private List<String> listNames(String dir, String ext) {
        String ls = Root.run("ls " + S + "/" + dir + " 2>/dev/null");
        List<String> names = new ArrayList<>();
        for (String f : ls.split("\\s+")) if (f.endsWith(ext)) names.add(f.substring(0, f.length() - ext.length()));
        return names;
    }

    private void refresh() {
        final String fixSel = selectedFixes();
        new Thread(() -> {
            boolean root = Root.available();
            final boolean fellBack = Root.consumeFallback();
            final String backend = root ? Root.shortBackend() : "none";
            final boolean tempRoot = root && Root.usingTemp() && Root.tempRootAlive();
            final boolean tempSupported = TempRoot.hasProfile(this);
            final boolean bb = root && Busybox.available();
            final boolean bbStaged = bb && Busybox.present();
            migrateLegacy();
            if (prefs.getBoolean("autoPrune", true)) {
                String pruned = Root.run(Storage.pruneCommand(S, 7));
                if (!pruned.isEmpty()) log(pruned);
            }
            final List<String> imgs = listNames("images", ".raw"), uds = listNames("userdata", ".img");
            String si = prefs.getString("image", ""), su = prefs.getString("udata", "");
            if (si.isEmpty() || !imgs.contains(si)) si = imgs.isEmpty() ? "" : imgs.get(0);
            if (su.isEmpty() || !uds.contains(su)) su = uds.isEmpty() ? "" : uds.get(0);
            String sys = si.isEmpty() ? "" : Root.run("ls -l " + S + "/images/" + si + ".raw 2>/dev/null | awk '{print $5}'");
            String ud = su.isEmpty() ? "" : Root.run("ls -l " + S + "/userdata/" + su + ".img 2>/dev/null | awk '{print $5}'");
            final String fsi = si, fsu = su;
            String ov = Root.run("grep -c . " + S + "/overlays.txt 2>/dev/null");
            String up = Root.run("pidof zygote_exec");
            String se = Root.run("getenforce");
            final List<Storage.Item> imageItems = Storage.list(S + "/images", ".raw");
            final List<Storage.Item> udataItems = Storage.list(S + "/userdata", ".img");
            final List<Storage.Item> backups = Storage.list(S + "/backups", ".tgz");
            final long free = FreeSpace.available(S);
            String usage = Root.run("used=$(du -sk " + S + "/images " + S + "/userdata " + S + "/backups 2>/dev/null | "
                    + "awk '{s+=$1} END {print s+0}'); parts=$(ls " + S + "/images/*.part " + S + "/userdata/*.part 2>/dev/null | "
                    + "grep -c .); echo \"$((used / 1024)) $parts\"").trim();
            String usageOut = "";
            try {
                String[] uparts = usage.split("\\s+");
                usageOut = L.f("Stored: %d MB · unfinished: %d", Long.parseLong(uparts[0]), Integer.parseInt(uparts[1]));
            } catch (Exception ignored) {}
            final String usageText = usageOut;
            final int nOn = fixSel.isEmpty() ? 0 : fixSel.split(",").length;
            final boolean running = !up.isEmpty();
            final String fsys = size(sys), fud = size(ud), fov = ov.matches("\\d+") ? ov : "0", fse = se;
            final boolean froot = root;
            runOnUiThread(() -> {
                imagePick.set(imgs, prefs.getString("image", ""));
                udPick.set(uds, prefs.getString("udata", ""));
                if (imageInfo != null) {
                    String detail = ImageMeta.describe(this, fsi, fsys);
                    setText(imageInfo, fsi.isEmpty() ? "No image selected."
                            : (detail.isEmpty() || detail.equals("size none")
                                ? "Metadata not recorded yet. Tap Verify." : detail));
                }
                busyboxReady = bb;
                busyboxStaged = bbStaged;
                if (fellBack) log("the temporary-root socket stopped answering; using su");
                refreshSettingsUi();
                reloadBootProfiles();
                reloadSlots();
                renderStorage(free, imageItems, udataItems, backups, usageText);
                refreshHostApps();
                refreshQueueUi();
                loadBootDiag();
                showStatus(froot, backend, tempRoot, tempSupported, running, fse, fsi, fsys, fsu, fud, nOn, fov);
            });
        }).start();
    }

    private void showStatus(boolean root, String backend, boolean tempRoot, boolean tempSupported, boolean running,
                            String se, String img, String imgSize,
                            String ud, String udSize, int fixOn, String overlays) {
        int bg, fg, dummy;
        String title, sub, chipT;
        if (!root) {
            bg = m.errorContainer; fg = m.onErrorContainer;
            chipT = "NO ROOT"; title = "Root needed";
            sub = tempSupported
                ? "Tap Get temporary root to run the bundled LSPrivilege exploit, or grant KernelSU superuser."
                : "No LSPrivilege profile for this kernel. Use KernelSU/APatch, or import a matching profile.";
        } else if (running) {
            bg = m.tertiaryContainer; fg = m.onTertiaryContainer;
            chipT = "RUNNING"; title = "Guest is running";
            sub = "Tap Return to host when you are done.";
        } else {
            bg = m.primaryContainer; fg = m.onPrimaryContainer;
            chipT = "READY";
            title = img.isEmpty() ? "Add an image" : "Ready to boot";
            sub = img.isEmpty() ? "Upload a system image in Library to get started."
                : img + (ud.isEmpty() ? "" : "  ·  " + ud);
        }
        heroBg.setColor(bg);
        for (TextView t : heroTexts) t.setTextColor(fg);
        for (TextView t : heroLabels) t.setTextColor(M3.alpha(fg, 0.72f));
        heroChip.setBackground(m.shape(M3.alpha(fg, 0.12f), 14));
        cookie.setColor(M3.alpha(fg, 0.12f));
        cookieRunning = running;
        cookie.setSpinning(running || busy);
        setText(heroChip, chipT);
        setText(heroTitle, title);
        setText(heroSub, sub);
        setText(stats.get("root"), root ? (tempRoot ? "OK (temporary)" : L.f("OK · %s", backend)) : "Not available");
        setText(stats.get("selinux"), se);
        setText(stats.get("image"), img.isEmpty() ? "none" : img + " · " + imgSize);
        setText(stats.get("udata"), ud.isEmpty() ? "none" : ud + " · " + udSize);
        setText(stats.get("fixes"), L.f("%d of %d enabled", fixOn, fixBoxes.size()));
        setText(stats.get("overlays"), overlays);
    }

    private static String size(String bytes) {
        try { return String.format("%.2f GB", Long.parseLong(bytes.trim()) / 1073741824.0); }
        catch (NumberFormatException e) { return "none"; }
    }

    // --------------------------------------------------------------- actions (logic unchanged)

    private void pick(int code) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, code);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == PICK_SYSTEM) {
            String base = clean(displayName(uri).replaceAll("(?i)(\\.(xz|gz|7z|zip|img|raw|bin))+$", ""));
            ask("Name for this system image", base.isEmpty() ? "image" : base,
                n -> task("import", () -> importSystem(uri, n)));
        } else if (req == PICK_OVERLAY) {
            pendingOverlay = uri;
            EditText target = field("", InputType.TYPE_CLASS_TEXT, 0);
            setHint(target, "/system/framework/services.jar");
            dialog("Path inside the guest this file replaces", null, target, "Add", () -> {
                String t = target.getText().toString().trim();
                task("overlay", () -> addOverlay(uri, t));
            }, "Cancel");
        } else if (req == PICK_EXPORT) {
            try {
                exportProfiles(uri);
                toast("Patch profiles exported");
            } catch (Exception e) {
                toastf("Export failed: %s", e.getMessage());
            }
        } else if (req == PICK_IMPORT) {
            try {
                importProfiles(uri);
            } catch (Exception e) {
                toastf("Import failed: %s", e.getMessage());
            }
        } else if (req == PICK_SOURCES) {
            try {
                String name = displayName(uri).replaceAll("(?i)\\.json$", "");
                Sources.Source source = Sources.importFile(this, uri, name);
                rebuildSources();
                loadCatalog();
                toastf("Added source %s", source.name);
            } catch (Exception e) {
                toastf("Source import failed: %s", e.getMessage());
            }
        } else if (req == PICK_DIAGNOSTICS) {
            task("diagnostics", () -> {
                exportDiagnostics(uri);
                runOnUiThread(() -> toast("Diagnostics exported"));
            });
        } else if (req == PICK_BACKUP_IMPORT) {
            task("import backup", () -> {
                importBackup(uri);
                runOnUiThread(() -> toast("Backup imported"));
            });
        } else if (req == PICK_SLOT_EXPORT) {
            final String name = slotExportName;
            task("export slot", () -> {
                exportSlot(uri, name);
                runOnUiThread(() -> toast("Slot exported"));
            });
        } else if (req == PICK_SLOT_IMPORT) {
            String base = displayName(uri).replaceAll("(?i)\\.(zip|json|gslot)$", "");
            ask("Name for the imported slot", base.isEmpty() ? "slot" : base,
                    n -> task("import slot", () -> importSlot(uri, n)));
        }
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        }
        return "file";
    }

    private void rename(String dir, String from, String ext, String to, String pref) {
        if (from.isEmpty()) return;
        Root.run("[ -e " + S + "/" + dir + "/" + to + ext + " ] || mv " + S + "/" + dir + "/" + from + ext
            + " " + S + "/" + dir + "/" + to + ext);
        if (from.equals(prefs.getString(pref, ""))) prefs.edit().putString(pref, to).apply();
        if ("images".equals(dir)) ImageMeta.rename(this, from, to);
        log("renamed " + from + " -> " + to);
    }

    private void removeNamed(String dir, String name, String ext) {
        if (name.isEmpty()) return;
        if (!Root.run("pidof zygote_exec").isEmpty()) { log("the guest is running: use RETURN TO HOST first"); return; }
        Root.run("rm -f " + S + "/" + dir + "/" + name + ext);
        if ("images".equals(dir)) ImageMeta.remove(this, name);
        log("deleted " + name);
    }

    /** Moves the single-file layout of older versions into the named libraries. */
    private void migrateLegacy() {
        if (!Root.run("pidof zygote_exec").isEmpty()) return;
        Root.run("mkdir -p " + S + "/images " + S + "/userdata; "
            + "[ -f " + S + "/system.raw ] && [ ! -e " + S + "/images/default.raw ] && mv " + S + "/system.raw " + S + "/images/default.raw; "
            + "[ -f " + S + "/userdata.img ] && [ ! -e " + S + "/userdata/default.img ] && mv " + S + "/userdata.img " + S + "/userdata/default.img");
    }

    /** Path to a usable BusyBox for applets run directly from the app. */
    private String busyboxCmd() {
        if (Busybox.present()) return Busybox.STAGE_PATH;
        String found = Root.run("command -v busybox 2>/dev/null").trim();
        if (!found.isEmpty()) return found;
        return Root.BB;
    }

    private void doSetup() throws Exception {
        if (!Root.available()) {
            log("No root shell. Tap Get temporary root, or grant superuser to GsiBoot in your root manager, then retry.");
            setRootTest("No root shell available.");
            return;
        }
        String id = Root.run("id").trim();
        String backend = Root.backend();
        String se = Root.run("getenforce").trim();
        String socket = Root.tempRootAlive() ? "alive" : "not running";
        log("root backend: " + backend);
        log("root id: " + id);
        log("SELinux: " + se);
        log("temporary-root socket: " + socket);
        setRootTest(backend + " · " + se + " · socket " + socket);
        if (!Busybox.ensure(this, this::log)) {
            log("BusyBox unavailable");
            setRootTest(backend + " · BusyBox missing");
            return;
        }
        log("busybox: " + Root.run("test -x " + Busybox.STAGE_PATH + " && echo present || echo MISSING"));
        log("mke2fs: " + Root.run(busyboxCmd() + " --list | grep -qx mke2fs && echo present || echo MISSING"));
        Root.installScripts(this, this::log);
        log("setup done");
        setRootTest(backend + " · ready · " + se);
    }

    private void setRootTest(String text) {
        runOnUiThread(() -> { if (rootTestStatus != null) setText(rootTestStatus, text); });
    }

    /** Streams the picked file into system.raw, unwrapping archives and sparse images (including 7z). */
    private void importSystem(Uri uri, String imgName) throws Exception {
        String name = displayName(uri);
        log("importing " + name + " (this takes a few minutes)");
        InputStream raw = new BufferedInputStream(getContentResolver().openInputStream(uri), 1 << 20);
        if (raw == null) throw new IOException("cannot open the selected file");
        try {
            byte[] magic = ImageStream.peek(raw, 16);
            if (ImageStream.isSevenZip(magic)) {
                File tmp = new File(getCacheDir(),
                        "upload-" + Names.clean(imgName) + "-" + System.currentTimeMillis() + ".7z");
                log("saving 7z archive temporarily…");
                try (OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[1 << 20];
                    long done = 0, next = 256L << 20;
                    int n;
                    while ((n = raw.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (done >= next) { next = done + (256L << 20); log("  " + Names.humanBytes(done)); }
                    }
                }
                try {
                    GsiDownload.extractSevenZip(this, tmp, imgName, this::log);
                } finally {
                    if (!tmp.delete()) log("could not delete " + tmp);
                }
                prefs.edit().putString("image", imgName).apply();
                log("system image '" + imgName + "' saved and selected");
                return;
            }

            InputStream in = ImageStream.open(raw, this::log);
            boolean sparse = ImageStream.isSparse(ImageStream.peek(in, 8));
            Root.run("mkdir -p " + S + "/images");
            Root.run("rm -f " + S + "/images/" + imgName + ".part");
            Process p = Root.open("cat > " + S + "/images/" + imgName + ".part");
            ExtProbe out = new ExtProbe(p.getOutputStream());
            final long[] last = {0};
            if (sparse) {
                log("sparse image, expanding");
                SparseImage.expand(in, out, (d, t) -> {
                    if (d - last[0] > (256L << 20)) {
                        last[0] = d;
                        log(String.format("  %d / %d MB", d >> 20, t >> 20));
                    }
                });
            } else {
                byte[] buf = new byte[1 << 20];
                long n = 0;
                int r;
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    n += r;
                    if (n - last[0] > (256L << 20)) { last[0] = n; log("  " + (n >> 20) + " MB"); }
                }
            }
            out.close();
            in.close();
            p.waitFor();
            if (!out.isImage()) {
                Root.run("rm -f " + S + "/images/" + imgName + ".part");
                throw new IOException("not an ext4 or EROFS filesystem image. GSIs ship system.img as ext4 or EROFS (possibly sparse).");
            }
            Root.run("mv -f " + S + "/images/" + imgName + ".part " + S + "/images/" + imgName + ".raw; rm -rf " + S + "/apex_cache");
            ImageMeta.store(this, imgName, out.fs(), out.count(), false);
            prefs.edit().putString("image", imgName).apply();
            log("system image '" + imgName + "' saved and selected");
        } finally {
            try { raw.close(); } catch (IOException ignored) {}
        }
    }

    private void addOverlay(Uri uri, String target) throws Exception {
        if (!target.startsWith("/")) throw new IOException("target must be an absolute path inside the guest");
        String name = displayName(uri).replaceAll("[^A-Za-z0-9._-]", "_");
        Root.run("mkdir -p " + S + "/overlays");
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            Root.pipeTo(in, S + "/overlays/" + name);
        }
        Root.run("grep -v '|" + target + "$' " + S + "/overlays.txt > " + S + "/overlays.tmp 2>/dev/null; "
            + "echo '" + name + "|" + target + "' >> " + S + "/overlays.tmp; mv " + S + "/overlays.tmp " + S + "/overlays.txt");
        log("overlay " + name + " -> " + target);
    }

    private void doDeleteUserdata(String name) throws Exception {
        if (name.isEmpty()) return;
        if (!Root.run("pidof zygote_exec").isEmpty() || !Root.run("grep -c " + S + "/data /proc/mounts").trim().equals("0")) {
            log("the guest is running or still mounted: use RETURN TO HOST first");
            return;
        }
        String f = S + "/userdata/" + name + ".img";
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot detach loop devices"); return; }
        String bb = busyboxCmd();
        // Loop devices keep the file alive (and its space allocated) until detached.
        Root.run("for b in /sys/block/loop*/loop/backing_file; do case \"$(cat $b 2>/dev/null)\" in *"
            + f + "*) " + bb + " losetup -d /dev/block/$(basename $(dirname $(dirname $b)));; esac; done");
        Root.run("rm -f " + f + " " + S + "/netperm_host.bin");
        Root.run("rm -rf " + S + "/data/* 2>/dev/null");
        log("userdata '" + name + "' deleted");
    }

    private void doUserdata(String name) throws Exception {
        int gb = parse(sizeGb, 16);
        if (!Busybox.ensure(this, this::log)) { log("BusyBox unavailable; cannot create userdata"); return; }
        long need = (long) gb * 1073741824L;
        long free = FreeSpace.available(S);
        if (free >= 0 && free < need) {
            log("WARNING: not enough free space for a " + gb + " GB partition (only "
                    + Names.humanBytes(free) + " free). The image is sparse, but the guest will stop "
                    + "when the disk fills. Free space or choose a smaller size.");
            if (free < need / 2) {
                log("aborting: less than half the requested size is free");
                return;
            }
        }
        String f = S + "/userdata/" + name + ".img";
        log("creating " + gb + " GB sparse userdata '" + name + "'");
        Root.run("mkdir -p " + S + "/userdata; rm -f " + f);
        Root.run("dd if=/dev/zero of=" + f + " bs=1M count=0 seek=" + (gb * 1024L));
        // -e remount-ro: Android's mke2fs.conf defaults to "errors = panic", which turns any
        // filesystem error in this image into a kernel panic and a hard reset of the phone.
        log(Root.run(busyboxCmd() + " mke2fs -t ext4 -F -e remount-ro -L gsidata " + f + " 2>&1 | tail -n 3"));
        if (Root.run("ls " + f).isEmpty()) log("failed to create image");
        else prefs.edit().putString("udata", name).apply();
    }

    private void writeConfig() {
        String cfg = "SHARE_MEDIA=" + (shareMedia.isChecked() ? 1 : 0) + "\n"
            + "SELINUX_PERMISSIVE=" + (permissive.isChecked() ? 1 : 0) + "\n"
            + "BOOT_TIMEOUT=" + parse(timeoutSec, 300) + "\n"
            + "BOOT_PROFILE=" + prefs.getString("lastBootProfile", "") + "\n"
            + "OVERLAYS=" + selectedFixes() + "\n"
            + (imagePick.get().isEmpty() ? "" : "SYSTEM_IMG=" + S + "/images/" + imagePick.get() + ".raw\n")
            + (udPick.get().isEmpty() ? "" : "USERDATA_IMG=" + S + "/userdata/" + udPick.get() + ".img\n");
        Root.run("printf '%s' '" + cfg + "' > " + S + "/config.env");
    }

    private void doBoot() throws Exception {
        if (!Root.available()) { log("no root"); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox missing; open Settings and download it, then retry."); return; }
        // Auto-save the configuration that is about to boot. It becomes "Last boot"; the
        // guest writes a success marker once its home screen answers. A named profile that
        // was loaded stays the active profile, so its success mark updates too.
        String active = prefs.getString("lastBootProfile", "");
        BootProfiles.save(this, snapshotProfile("Last boot"));
        if (active.isEmpty() || BootProfiles.find(this, active) == null) active = "Last boot";
        prefs.edit().putString("lastBootProfile", active).apply();
        if (prefs.getBoolean("autoSnapshot", false)) {
            GuestSlots.Slot slot = selectedSlot();
            if (slot != null && !slot.udata.isEmpty()) {
                try { snapshotSlot(slot.name); }
                catch (Exception e) { log("auto-snapshot failed: " + e); }
            }
        }
        Root.installScripts(this, s -> {});
        writeConfig();
        Root.run("date +%s > " + S + "/boot_attempt");
        log("launching; the screen will go black and the guest takes over");
        flushLog();
        Root.run("nohup /system/bin/sh " + S + "/gsi_switch.sh > " + S + "/switch.log 2>&1 < /dev/null &");
        Thread.sleep(4000);
        log(Root.run("tail -n 20 " + S + "/switch.log"));
    }

    private void doReturn() {
        // Works from the host, or from inside the guest by entering init's mount namespace.
        String out = Root.run("if [ -f " + S + "/gsi_return.sh ]; then /system/bin/sh " + S + "/gsi_return.sh; "
            + "else " + busyboxCmd() + " nsenter -t 1 -m /system/bin/sh " + S + "/gsi_return.sh; fi");
        log(out);
    }

    /**
     * Output filter that notices the filesystem superblock magic: ext2/3/4 (0xEF53 at offset 1080)
     * or EROFS (0xE0F5E1E2 at offset 1024, stored little-endian as E2 E1 F5 E0).
     */
    private static final class ExtProbe extends FilterOutputStream {
        private long pos, count;
        private int b0 = -1, b1 = -1;
        private final int[] erofs = {-1, -1, -1, -1};
        ExtProbe(OutputStream o) { super(o); }
        long count() { return count; }
        boolean isExt() { return b0 == 0x53 && b1 == 0xEF; }
        boolean isErofs() {
            return erofs[0] == 0xE2 && erofs[1] == 0xE1 && erofs[2] == 0xF5 && erofs[3] == 0xE0;
        }
        String fs() { return isErofs() ? "erofs" : (isExt() ? "ext4" : ""); }
        boolean isImage() { return isExt() || isErofs(); }
        @Override public void write(int b) throws IOException { out.write(b); track(b); }
        @Override public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            if (pos <= 1081 && pos + len > 1024) {
                for (int i = 0; i < len; i++) {
                    long p = pos + i;
                    if (p == 1080) b0 = b[off + i] & 0xff;
                    else if (p == 1081) b1 = b[off + i] & 0xff;
                    else if (p >= 1024 && p <= 1027) erofs[(int) (p - 1024)] = b[off + i] & 0xff;
                }
            }
            pos += len;
            count += len;
        }
        private void track(int b) {
            if (pos == 1080) b0 = b & 0xff;
            else if (pos == 1081) b1 = b & 0xff;
            else if (pos >= 1024 && pos <= 1027) erofs[(int) (pos - 1024)] = b & 0xff;
            pos++;
            count++;
        }
    }
}
