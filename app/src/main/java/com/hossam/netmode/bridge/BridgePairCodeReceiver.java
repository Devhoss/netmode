package com.hossam.netmode.bridge;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/** Receives the six-digit code from the pairing notification and performs the pairing. */
public class BridgePairCodeReceiver extends BroadcastReceiver {

    private static final String TAG = "NetModeBridge";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !BridgePairingNotifications.ACTION_CODE.equals(intent.getAction())) {
            return;
        }
        Bundle results = RemoteInput.getResultsFromIntent(intent);
        CharSequence code = results == null ? null
                : results.getCharSequence(BridgePairingNotifications.EXTRA_REPLY);
        int port = intent.getIntExtra("port", 0);
        String value = code == null ? "" : code.toString().trim();
        if (value.isEmpty() || port <= 0) {
            BridgePairingNotifications.cancelCodeRequest(context);
            BridgePairingNotifications.showStatus(context, "Pairing cancelled",
                    "No code was entered, or no pairing port was found. Reopen Settings → Wireless "
                            + "debugging → \"Pair device with pairing code\", then pair again.", false);
            return;
        }
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                BridgePairingNotifications.showStatus(context, "Pairing…",
                        "Sending the code to this phone's own adbd on 127.0.0.1:" + port, true);
                boolean ok = NativeBridgeBackendHolder.get(context).pair(port, value);
                Log.i(TAG, "pair ok=" + ok);
                BridgePairingNotifications.cancelCodeRequest(context);
                BridgePairingNotifications.showStatus(context, ok ? "Paired" : "Pairing rejected",
                        ok ? "NetMode can now start its helper. Keep Wireless debugging on while you use it."
                                : "The code was refused or expired. Reopen the pairing dialog and retry.",
                        false);
            } catch (Throwable t) {
                Log.i(TAG, "pair failed: " + t);
                BridgePairingNotifications.cancelCodeRequest(context);
                BridgePairingNotifications.showStatus(context, "Pairing failed", describe(t), false);
            } finally {
                pending.finish();
            }
        }, "bridge-pair").start();
    }

    static String describe(Throwable t) {
        String message = String.valueOf(t);
        if (message.contains("ECONNREFUSED")) {
            return "The pairing port closed. The pairing dialog on the Settings screen has to stay open "
                    + "while the code is entered.";
        }
        if (message.contains("peer info") || message.contains("Wrong") || message.contains("crypto")
                || message.contains("auth")) {
            return "That code did not match. Codes expire quickly — reopen the dialog and retry.";
        }
        return message;
    }
}
