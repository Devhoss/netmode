package com.hossam.netmode.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restarts the keep-ready service after a reboot or an in-place app update when the user has left
 * automatic recovery enabled. It never starts a helper by itself: the service waits for Wireless
 * debugging to advertise a port.
 */
public final class BridgeBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (NativeBridgeBackendHolder.get(context).keepReady()) {
            BridgeKeeperService.ensureStarted(context);
        }
    }
}
