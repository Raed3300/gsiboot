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
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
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
import java.util.Map;

import com.gsiboot.Widgets.Icon;
import com.gsiboot.Widgets.M3Switch;
import com.gsiboot.Widgets.MorphButton;

public class MainActivity extends Activity {
    private static final int PICK_SYSTEM = 1, PICK_OVERLAY = 2, PICK_EXPORT = 3, PICK_IMPORT = 4,
            PICK_SOURCES = 5, PICK_DIAGNOSTICS = 6;
    private static final String S = Root.STAGE;
    private static final int PAGES = 5;

    private M3 m;
    private final ScrollView[] scrolls = new ScrollView[PAGES];
    private final int[] scrollPos = new int[PAGES];
    private Widgets.NavBar nav;
    private int page = -1;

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

    // Catalog page
    private LinearLayout catalogList, catalogSources;
    private TextView catalogStatus;
    private EditText catalogSearchBox;
    private M3Switch catalogVerified;
    private final List<Sources.Entry> catalogEntries = new ArrayList<>();
    private String catalogQuery = "";
    private boolean catalogVerifiedOnly;
    private boolean downloadRunning;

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

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        prefs = getSharedPreferences("gsiboot", MODE_PRIVATE);
        Root.init(this);
        logFile = new File(getFilesDir(), "last-boot.log");
        if (logFile.length() > (2L << 20)) logFile.delete();
        m = new M3(this);
        buildUi();
        registerDownloadReceiver();
        requestNotificationPermission();
        refresh();
        if (!prefs.getBoolean("onboarded", false)) maybeOnboard();
    }

    @Override protected void onDestroy() {
        if (downloadReceiver != null) {
            try { unregisterReceiver(downloadReceiver); } catch (Exception ignored) {}
            downloadReceiver = null;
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
                    if (catalogStatus != null) catalogStatus.setText(text);
                } else if (DownloadService.STATE_DONE.equals(state)) {
                    downloadRunning = false;
                    toast(text == null ? "Download complete" : text);
                    loadCatalog();
                    refresh();
                } else {
                    downloadRunning = false;
                    toast(text == null ? state : text);
                    refresh();
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadService.ACTION_UPDATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(downloadReceiver, filter);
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
        e.setText(text);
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

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ------------------------------------------------------------------ dialogs (M3: 28 dp container, text buttons)

    private Dialog dialog(String title, String message, View content, String ok, Runnable onOk, String cancel) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = vertical();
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
            value.setText(g.isEmpty() ? "None yet" : g);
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
        opt.addView(switchRow("SELinux permissive", "While the guest runs; restored on return", permissive), lp(-1, -2, 18));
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
        logActions.addView(btn("Clear", Widgets.TEXT, null, v -> { logView.setText(""); history.setLength(0); }), new ViewGroupLP(m.dp(40)));
        c.addView(logActions, lp(-1, -2, 6));

        logView = new TextView(this);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setTextSize(11.5f);
        logView.setTextColor(m.onSurface);
        logView.setTextIsSelectable(true);
        logView.setPadding(m.dp(16), m.dp(14), m.dp(16), m.dp(14));
        logView.setContentDescription("Activity log");
        logView.setText("");
        logScroll = new ScrollView(this);
        logScroll.setBackground(m.shape(m.containerLow, 24));
        logScroll.addView(logView);
        c.addView(logScroll, lp(-1, m.dp(240), 10));
        return c;
    }

    // ------------------------------------------------------------------ page 2: Library

    private View buildLibraryPage() {
        LinearLayout c = pageBox();
        header(c, "STORAGE", "Library", "System images and the private storage each guest gets.");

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
        udRow.addView(btn("Delete", Widgets.DANGER, null, v -> confirm(
            "Delete the selected userdata partition? All its apps, accounts and settings are erased and the "
                + "space is freed. Your phone's real data and the system images are not touched.",
            () -> task("delete userdata", () -> doDeleteUserdata(udPick.get())))), new ViewGroupLP(m.dp(46)));
        ud.addView(udRow, lp(-1, -2, 14));
        c.addView(ud, lp(-1, -2, 10));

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

        catalogStatus = m.body("Loading catalog…");
        catalogStatus.setTextSize(14);
        c.addView(catalogStatus, lp(-1, -2, 16));

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(m.shape(m.containerHigh, 28));
        searchBox.setPadding(m.dp(18), 0, m.dp(18), 0);
        searchBox.addView(Widgets.iconView(m, Icon.SEARCH, m.onSurfaceVariant, 22));
        catalogSearchBox = new EditText(this);
        catalogSearchBox.setHint("Search Android version, variant, source…");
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
                    confirm("Remove the source \"" + s.name + "\"?", () -> {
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
        name.setHint("Source name");
        EditText url = field("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, 0);
        url.setHint("https://example.com/sources.json");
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
                        toast(count + " images added");
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> toast("Source rejected: " + e.getMessage()));
                }
            }).start();
        }, "Cancel");
    }

    private void loadCatalog() {
        if (catalogLoading) return;
        catalogLoading = true;
        if (catalogStatus != null) catalogStatus.setText("Loading sources…");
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
                catalogStatus.setText(found.isEmpty()
                        ? (error.isEmpty() ? "No images in these sources." : "Could not load: " + error)
                        : found.size() + " images from " + sourceCount + " source(s)"
                          + (error.isEmpty() ? "" : " · some sources failed: " + error));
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
            MorphButton action = btn(isSelected ? "Downloaded" : "Download",
                    isSelected ? Widgets.TEXT : Widgets.TONAL, null, v -> startCatalogDownload(entry));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, m.dp(44));
            ap.leftMargin = m.dp(12);
            top.addView(action, ap);
            card.addView(top);

            StringBuilder detail = new StringBuilder(entry.source);
            if (entry.urls.size() > 1) detail.append(" · ").append(entry.urls.size()).append(" mirrors");
            if (entry.verified()) detail.append(" · SHA-256 ✓");
            else detail.append(" · unverified");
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
        if (downloadRunning) {
            toast("A download is already running");
            return;
        }
        String space = entry.size > 0
                ? "\n\nDownload size: " + Names.humanBytes(entry.size)
                + ". The download and extraction need free space in the app cache and image store."
                : "\n\nFree space is checked before the download starts.";
        confirm("Download " + entry.label() + "?\n\nThe image is written to GsiBoot's private system-image store, "
                + "not to your phone's system partition." + space, () -> {
            downloadRunning = true;
            log("starting download: " + entry.label());
            if (catalogStatus != null) catalogStatus.setText("Starting " + entry.label() + "…");
            DownloadService.start(this, entry);
        });
    }

    // ------------------------------------------------------------------ page 5: Settings

    private View buildSettingsPage() {
        LinearLayout c = pageBox();
        header(c, "SETUP", "Settings", "Choose how GsiBoot gets root, install the runtime tools, and prepare Shizuku.");

        c.addView(section("Root method"), lp(-2, -2, 24));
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
            busyboxStatus.setText(busyboxReady
                    ? "BusyBox is available" + (busyboxStaged ? " at " + Busybox.STAGE_PATH : " (from the root manager)")
                    : "Not installed yet. Use the button below to download it.");
        }
        if (shizukuStatus != null) {
            shizukuStatus.setText(isShizukuInstalled() ? "Shizuku is installed." : "Shizuku is not installed.");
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
            c.addView(m.body("overlay library missing: " + e), lp(-2, -2, 16));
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
        search.setHint("Search fixes");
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
                badge.setText(on + " / " + ids.size());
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
        if (fixSummary != null) fixSummary.setText(on + " of " + fixBoxes.size() + " fixes enabled");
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

    // ------------------------------------------------------------------ tasks, log, settings

    private void log(String s) {
        synchronized (history) {
            history.append(s).append('\n');
            if (history.length() > 600_000) history.delete(0, history.length() - 400_000);
        }
        runOnUiThread(() -> {
            if (logView == null) return;
            logView.append(s + "\n");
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
        dialog("Setup " + (step + 1) + " of " + steps.length, steps[step][1], null, ok, () -> {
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
            finally { busy = false; runOnUiThread(() -> { setBusyUi(false); refresh(); }); }
        }).start();
    }

    private void setBusyUi(boolean on) {
        runOnUiThread(() -> {
            wavy.setVisibility(on ? View.VISIBLE : View.GONE);
            cookie.setSpinning(on || cookieRunning);
            float a = on ? 0.55f : 1f;
            bootBtn.setAlpha(a);
            returnBtn.setAlpha(a);
            setupBtn.setAlpha(a);
            if (tempBtn != null) tempBtn.setAlpha(a);
        });
    }

    private interface ThrowingRunnable { void run() throws Exception; }

    private boolean cookieRunning;

    private void saveSettings() {
        if (sizeGb == null || timeoutSec == null || shareMedia == null) return;
        int gb = parse(sizeGb, 16), to = parse(timeoutSec, 300);
        prefs.edit().putInt("sizeGb", gb).putInt("timeout", to)
            .putBoolean("shareMedia", shareMedia.isChecked())
            .putBoolean("permissive", permissive.isChecked())
            .putString("overlays", selectedFixes()).apply();
    }

    @Override protected void onPause() {
        saveSettings();
        if (page >= 0 && page < scrolls.length && scrolls[page] != null) scrollPos[page] = scrolls[page].getScrollY();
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
            final int nOn = fixSel.isEmpty() ? 0 : fixSel.split(",").length;
            final boolean running = !up.isEmpty();
            final String fsys = size(sys), fud = size(ud), fov = ov.matches("\\d+") ? ov : "0", fse = se;
            final boolean froot = root;
            runOnUiThread(() -> {
                imagePick.set(imgs, prefs.getString("image", ""));
                udPick.set(uds, prefs.getString("udata", ""));
                if (imageInfo != null) {
                    String detail = ImageMeta.describe(this, fsi, fsys);
                    imageInfo.setText(fsi.isEmpty() ? "No image selected."
                            : (detail.isEmpty() || detail.equals("size none")
                                ? "Metadata not recorded yet. Tap Verify." : detail));
                }
                busyboxReady = bb;
                busyboxStaged = bbStaged;
                if (fellBack) log("the temporary-root socket stopped answering; using su");
                refreshSettingsUi();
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
        heroChip.setText(chipT);
        heroTitle.setText(title);
        heroSub.setText(sub);
        stats.get("root").setText(root ? (tempRoot ? "OK (temporary)" : "OK · " + backend) : "Not available");
        stats.get("selinux").setText(se);
        stats.get("image").setText(img.isEmpty() ? "none" : img + " · " + imgSize);
        stats.get("udata").setText(ud.isEmpty() ? "none" : ud + " · " + udSize);
        stats.get("fixes").setText(fixOn + " of " + fixBoxes.size() + " enabled");
        stats.get("overlays").setText(overlays);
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
            target.setHint("/system/framework/services.jar");
            dialog("Path inside the guest this file replaces", null, target, "Add", () -> {
                String t = target.getText().toString().trim();
                task("overlay", () -> addOverlay(uri, t));
            }, "Cancel");
        } else if (req == PICK_EXPORT) {
            try {
                exportProfiles(uri);
                toast("Patch profiles exported");
            } catch (Exception e) {
                toast("Export failed: " + e.getMessage());
            }
        } else if (req == PICK_IMPORT) {
            try {
                importProfiles(uri);
            } catch (Exception e) {
                toast("Import failed: " + e.getMessage());
            }
        } else if (req == PICK_SOURCES) {
            try {
                String name = displayName(uri).replaceAll("(?i)\\.json$", "");
                Sources.Source source = Sources.importFile(this, uri, name);
                rebuildSources();
                loadCatalog();
                toast("Added source " + source.name);
            } catch (Exception e) {
                toast("Source import failed: " + e.getMessage());
            }
        } else if (req == PICK_DIAGNOSTICS) {
            task("diagnostics", () -> {
                exportDiagnostics(uri);
                runOnUiThread(() -> toast("Diagnostics exported"));
            });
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
        runOnUiThread(() -> { if (rootTestStatus != null) rootTestStatus.setText(text); });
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
            + "OVERLAYS=" + selectedFixes() + "\n"
            + (imagePick.get().isEmpty() ? "" : "SYSTEM_IMG=" + S + "/images/" + imagePick.get() + ".raw\n")
            + (udPick.get().isEmpty() ? "" : "USERDATA_IMG=" + S + "/userdata/" + udPick.get() + ".img\n");
        Root.run("printf '%s' '" + cfg + "' > " + S + "/config.env");
    }

    private void doBoot() throws Exception {
        if (!Root.available()) { log("no root"); return; }
        if (!Busybox.ensure(this, this::log)) { log("BusyBox missing; open Settings and download it, then retry."); return; }
        Root.installScripts(this, s -> {});
        writeConfig();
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
