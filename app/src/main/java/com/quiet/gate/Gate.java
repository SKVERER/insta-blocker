package com.quiet.gate;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** All rules live here. State is stored locally; the decision is drawn at request time and revealed after WAIT_MS. */
public final class Gate {
    public static final long WAIT_MS = 20 * 60 * 1000L;   // time until the answer
    public static final long ACCESS_MS = 20 * 60 * 1000L; // how long an approval keeps Instagram open
    public static final int QUIET_END_MIN = 5 * 60 + 30;    // closed every night 00:00–05:30
    public static final int MAX_PER_DAY = 2;
    private static final double[] CHANCE = {0.5, 0.3};    // 1st request 50%, 2nd 30%

    public static final int NONE = 0, APPROVED = 1, DENIED = 2;

    private static final SecureRandom RND = new SecureRandom();
    private final SharedPreferences p;

    public Gate(Context c) {
        p = c.getApplicationContext().getSharedPreferences("gate", Context.MODE_PRIVATE);
    }

    private static int day(long t) {
        return Integer.parseInt(new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(t)));
    }

    /** True between 00:00 and 05:30 – Instagram stays closed, even if an access window was running. */
    public static boolean quiet(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) < QUIET_END_MIN;
    }

    private static long nextMidnight(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_YEAR, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Rolls the day over and reveals a pending answer once its time has come. */
    public synchronized void refresh(long now) {
        int today = day(now);
        if (today > p.getInt("day", 0)) { // only forward: moving the clock back does not reset the count
            p.edit().putInt("day", today).putInt("count", 0)
                    .putBoolean("token", false).putInt("last", NONE).commit();
        }
        long at = p.getLong("pendingAt", 0);
        if (at > 0 && now >= at + WAIT_MS) {
            boolean ok = p.getBoolean("pendingOk", false);
            p.edit().putLong("pendingAt", 0).putBoolean("token", ok)
                    .putInt("last", ok ? APPROVED : DENIED).putBoolean("announce", true).commit();
        }
    }

    public synchronized boolean request(long now) {
        refresh(now);
        int count = p.getInt("count", 0);
        if (quiet(now) || isOpen(now) || pendingAt() > 0 || hasToken() || count >= MAX_PER_DAY) return false;
        boolean ok = RND.nextDouble() < CHANCE[count];
        p.edit().putInt("count", count + 1).putLong("pendingAt", now)
                .putBoolean("pendingOk", ok).putInt("last", NONE).commit();
        return true;
    }

    /** Spends an approval and opens access for ACCESS_MS (cut off at midnight). */
    public synchronized boolean open(long now) {
        refresh(now);
        if (quiet(now) || !hasToken()) return false;
        long until = Math.min(now + ACCESS_MS, nextMidnight(now)); // never runs past midnight
        p.edit().putBoolean("token", false).putLong("openUntil", until).putInt("last", NONE).commit();
        return true;
    }

    /** Returns true once per revealed answer, so it is announced only once. */
    public synchronized boolean consumeAnnounce() {
        boolean a = p.getBoolean("announce", false);
        if (a) p.edit().putBoolean("announce", false).commit();
        return a;
    }

    public boolean isOpen(long now) { return !quiet(now) && now < openUntil(); }
    public long openUntil() { return p.getLong("openUntil", 0); }
    public long pendingAt() { return p.getLong("pendingAt", 0); }
    public boolean hasToken() { return p.getBoolean("token", false); }
    public int last() { return p.getInt("last", NONE); }
    public int remaining() { return Math.max(0, MAX_PER_DAY - p.getInt("count", 0)); }
}
