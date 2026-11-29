package com.quiet.gate;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** Fires when the answer is due (and after reboot, to re-arm a pending answer). */
public class DecisionReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "gate";

    public static void schedule(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, DecisionReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        Gate g = new Gate(c);
        long now = System.currentTimeMillis();
        g.refresh(now);

        long at = g.pendingAt();
        if (at > 0) { // not due yet (boot, or an early alarm) – re-arm
            schedule(c, Math.max(at + Gate.WAIT_MS, now + 1000));
            return;
        }
        if (g.consumeAnnounce()) notify(c, g.last() == Gate.APPROVED ? "אושר" : "נדחה");
    }

    private static void notify(Context c, String text) {
        if (Build.VERSION.SDK_INT >= 33 &&
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;

        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.app_name),
                NotificationManager.IMPORTANCE_HIGH));

        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_dot)
                .setContentTitle(text)
                .setColor(0xFF000000)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        nm.notify(1, n);
    }
}
