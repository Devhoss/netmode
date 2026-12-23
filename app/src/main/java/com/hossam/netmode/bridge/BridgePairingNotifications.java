package com.hossam.netmode.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;

/** All bridge messaging in one place: why pairing exists, how to pair, and how it went. */
public final class BridgePairingNotifications {

    static final String CHANNEL = "bridge";
    static final String ACTION_CODE = "com.hossam.netmode.bridge.PAIR_CODE";
    static final String EXTRA_REPLY = "reply";
    public static final int ID_CODE = 11;
    public static final int ID_STATUS = 12;

    private BridgePairingNotifications() {
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Bridge pairing",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Pairing with this phone's own Wireless debugging, used to start "
                + "NetMode's shell helper");
        nm.createNotificationChannel(channel);
    }

    /** Asks for the six-digit code without stealing focus from the Settings dialog. */
    public static void showCodeRequest(Context context, int pairingPort) {
        ensureChannel(context);
        Intent reply = new Intent(context, BridgePairCodeReceiver.class)
                .setAction(ACTION_CODE)
                .putExtra("port", pairingPort);
        PendingIntent pending = PendingIntent.getBroadcast(context, 1, reply,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);

        String explanation = "Pairing is required once so NetMode can start its own helper as the shell "
                + "user and switch network modes without root or Shizuku.\n\n"
                + "1. Keep Settings → Developer options → Wireless debugging open\n"
                + "2. Tap \"Pair device with pairing code\"\n"
                + "3. Enter the six-digit code shown there (pairing port " + pairingPort + ")";

        Notification.Builder builder = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("Type the 6-digit pairing code")
                .setContentText("Open this notification, tap Enter code, type the 6 digits Settings shows, Send")
                .setStyle(new Notification.BigTextStyle().bigText(explanation))
                .setOngoing(true)
                .setAutoCancel(false);

        RemoteInput remoteInput = new RemoteInput.Builder(EXTRA_REPLY)
                .setLabel("Six-digit code")
                .setAllowFreeFormInput(true)
                .build();
        builder.addAction(new Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_input_add),
                "Enter code", pending).addRemoteInput(remoteInput).build());

        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            // One notification at a time: the "looking for the port" card would group and hide the action.
            nm.cancel(ID_STATUS);
            nm.notify(ID_CODE, builder.build());
        }
    }

    public static void showStatus(Context context, String title, String text, boolean ongoing) {
        ensureChannel(context);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOngoing(ongoing)
                .setTimeoutAfter(ongoing ? 0 : 10_000)
                .build();
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(ID_STATUS, notification);
        }
    }

    /** Clears the code prompt, including the "sending" spinner left by a RemoteInput reply. */
    public static void cancelCodeRequest(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(ID_CODE);
        }
    }

    public static void cancelAll(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancelAll();
        }
    }
}
