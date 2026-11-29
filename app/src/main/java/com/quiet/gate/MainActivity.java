package com.quiet.gate;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** One screen, black and white: a word or a countdown, an optional line, an optional button. */
public class MainActivity extends Activity {

    private static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;

    private Gate gate;
    private FillText big;
    private TextView small, button;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { render(); handler.postDelayed(this, 1000); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        gate = new Gate(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(BLACK);

        big = new FillText(this);
        big.setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 56, getResources().getDisplayMetrics()));
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        small = text(16, "sans-serif-light");
        small.setLetterSpacing(0.3f);
        small.setPadding(0, dp(8), 0, 0);

        button = text(15, "sans-serif-light");
        button.setLetterSpacing(0.2f);
        button.setPadding(dp(36), dp(14), dp(36), dp(14));
        GradientDrawable border = new GradientDrawable();
        border.setStroke(dp(1), WHITE);
        button.setBackground(border);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(56);

        col.addView(big, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        col.addView(small);
        col.addView(button, lp);
        setContentView(col);

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override protected void onResume() { super.onResume(); handler.post(tick); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    private void render() {
        long now = System.currentTimeMillis();
        gate.refresh(now);
        gate.consumeAnnounce(); // seen here, no need for a notification

        if (!serviceOn()) {
            show("כבוי", null, "הפעלה",
                    v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            return;
        }
        if (gate.isOpen(now)) {
            show(clock(gate.openUntil() - now), "פתוח", null, null);
            return;
        }
        long at = gate.pendingAt();
        if (at > 0) {
            show("ממתין", (now - at) / (float) Gate.WAIT_MS, null, null, null);
            return;
        }
        if (Gate.quiet(now)) {
            show("נעול", "05:30", null, null);
            return;
        }
        if (gate.hasToken()) {
            show("אושר", null, "כניסה", v -> {
                if (gate.open(System.currentTimeMillis())) {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/")));
                }
            });
            return;
        }
        int left = gate.remaining();
        show(gate.last() == Gate.DENIED ? "נדחה" : "נעול", dots(left),
                left > 0 ? "בקשה" : null,
                v -> {
                    long t = System.currentTimeMillis();
                    if (gate.request(t)) DecisionReceiver.schedule(this, gate.pendingAt() + Gate.WAIT_MS);
                    render();
                });
    }

    private void show(String head, String line, String action, View.OnClickListener onClick) {
        show(head, 1f, line, action, onClick);
    }

    private void show(String head, float fill, String line, String action, View.OnClickListener onClick) {
        big.set(head, fill);
        small.setText(line == null ? "" : line);
        small.setVisibility(line == null ? View.GONE : View.VISIBLE);
        button.setVisibility(action == null ? View.INVISIBLE : View.VISIBLE);
        button.setText(action == null ? "" : action);
        button.setOnClickListener(onClick);
    }

    private boolean serviceOn() {
        String list = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName me = new ComponentName(this, GuardService.class);
        for (String s : list.split(":")) {
            ComponentName c = ComponentName.unflattenFromString(s);
            if (me.equals(c)) return true;
        }
        return false;
    }

    private static String clock(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    private static String dots(int left) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Gate.MAX_PER_DAY; i++) sb.append(i < left ? "●" : "○").append(i + 1 < Gate.MAX_PER_DAY ? " " : "");
        return sb.toString();
    }

    private TextView text(int sp, String family) {
        TextView t = new TextView(this);
        t.setTextColor(WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
