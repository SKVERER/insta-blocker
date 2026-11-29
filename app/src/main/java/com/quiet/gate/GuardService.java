package com.quiet.gate;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Watches the foreground window. Blocks the Instagram app, and any browser whose
 * address bar shows an Instagram address – unless an approved access window is open.
 */
public class GuardService extends AccessibilityService {

    private static final Pattern IG =
            Pattern.compile("\\b(instagram\\.com|instagr\\.am|ig\\.me)\\b");

    private static final Set<String> APPS = new HashSet<>(Arrays.asList(
            "com.instagram.android", "com.instagram.lite"));

    // Known browsers; every other app that opens http links is added at runtime.
    private static final String[] KNOWN_BROWSERS = {
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
            "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.opera.mini.native",
            "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser",
            "com.yandex.browser", "com.google.android.googlequicksearchbox"
    };

    private static final String[] URL_ID_HINTS = {"url", "location", "address", "omnibox", "omnibar"};

    private final Set<String> browsers = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Gate gate;
    private long browsersAt, lastBlock;
    private boolean queued;

    private final Runnable check = () -> { queued = false; check(); };
    // Periodic check, so Instagram is closed on time (end of window, midnight) even when nothing moves on screen.
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() { check(); handler.postDelayed(this, 5000); }
    };

    @Override
    protected void onServiceConnected() {
        gate = new Gate(this);
        loadBrowsers();
        handler.removeCallbacks(heartbeat);
        handler.postDelayed(heartbeat, 5000);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void loadBrowsers() {
        browsers.clear();
        browsers.addAll(Arrays.asList(KNOWN_BROWSERS));
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"));
        i.addCategory(Intent.CATEGORY_BROWSABLE);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(i, PackageManager.MATCH_ALL)) {
            browsers.add(r.activityInfo.packageName);
        }
        browsers.remove(getPackageName());
        browsersAt = SystemClock.uptimeMillis();
    }

    private boolean watched(String pkg) {
        if (APPS.contains(pkg)) return true;
        if (SystemClock.uptimeMillis() - browsersAt > 10 * 60 * 1000L) loadBrowsers();
        return browsers.contains(pkg);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null || gate == null) return;
        if (!watched(e.getPackageName().toString())) return;
        // at most one check per 250 ms, always with a trailing check
        if (!queued) { queued = true; handler.postDelayed(check, 250); }
    }

    private void check() {
        long now = SystemClock.uptimeMillis();
        if (now - lastBlock < 1500) return;
        if (gate.isOpen(System.currentTimeMillis())) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return;
        String pkg = root.getPackageName().toString();

        if (APPS.contains(pkg)) { block(true); return; }
        if (browsers.contains(pkg) && showsInstagram(root)) block(false);
    }

    private static boolean showsInstagram(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
        q.add(root);
        int n = 0;
        while (!q.isEmpty() && n++ < 800) {
            AccessibilityNodeInfo x = q.poll();
            if (isAddressField(x)) {
                CharSequence t = x.getText();
                if (t != null && IG.matcher(t.toString().toLowerCase(Locale.ROOT)).find()) return true;
            }
            for (int i = 0; i < x.getChildCount(); i++) {
                AccessibilityNodeInfo c = x.getChild(i);
                if (c != null) q.add(c);
            }
        }
        return false;
    }

    private static boolean isAddressField(AccessibilityNodeInfo x) {
        String id = x.getViewIdResourceName();
        if (id != null) {
            String s = id.toLowerCase(Locale.ROOT);
            int k = s.indexOf(":id/");
            if (k >= 0) s = s.substring(k + 4);
            for (String h : URL_ID_HINTS) if (s.contains(h)) return true;
        }
        CharSequence cls = x.getClassName();
        return cls != null && cls.toString().endsWith("EditText");
    }

    private void block(boolean app) {
        lastBlock = SystemClock.uptimeMillis();
        performGlobalAction(app ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)), 300);
    }

    @Override
    public void onInterrupt() { }
}
