package com.hossam.netmode.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import com.hossam.netmode.MainActivity;
import com.hossam.netmode.R;
import com.hossam.netmode.ui.ManualModeActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps the user-enabled bridge recoverable in the background.
 * <p>
 * The helper itself is a separate uid-2000 process, so this service does nothing while it answers.
 * When the helper is gone (after a reboot, or when an OEM kills it together with Wireless debugging),
 * the service listens for adbd's advertised connect port and relaunches the helper as soon as
 * Wireless debugging is available again. It never turns Wireless debugging on and never writes a
 * debugging setting. An explicit Stop / Forget switches it off.
 */
public final class BridgeKeeperService extends Service {

    private static final String ACTION_ENSURE = "com.hossam.netmode.action.KEEP_READY";
    private static final String ACTION_CHECK = "com.hossam.netmode.action.CHECK_HELPER";
    private static final String CHANNEL = "bridge_keeper";
    private static final int NOTIFICATION_ID = 13;

    private static final long ALIVE_POLL_MS = 60_000;
    private static final long MISSING_POLL_MS = 30_000;
    private static final long RECONNECT_RETRY_MS = 30_000;

    private static final int STATE_UNKNOWN = -1;
    private static final int STATE_MISSING = 0;
    private static final int STATE_ALIVE = 1;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean checking = new AtomicBoolean();
    private final AtomicBoolean connecting = new AtomicBoolean();
    private final Runnable checkRunnable = this::startCheck;
    private boolean destroyed;
    private boolean discoveryRestartPending;
    private final Runnable restartDiscoveryRunnable = () -> {
        discoveryRestartPending = false;
        if (!destroyed) {
            startDiscovery();
        }
    };

    private ExecutorService io;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback networkCallback;
    private BridgePortDiscovery discovery;
    private volatile int candidatePort = -1;
    private volatile long lastAttemptMs;
    private int notifiedState = STATE_UNKNOWN;

    /** Start (or wake) the service only when the user still wants automatic recovery. */
    public static void ensureStarted(Context context) {
        if (!NativeBridgeBackendHolder.get(context).keepReady()) {
            return;
        }
        try {
            context.startForegroundService(new Intent(context, BridgeKeeperService.class)
                    .setAction(ACTION_ENSURE));
        } catch (Throwable ignored) {
            // background-start restrictions on an OEM build: the next foreground visit retries
        }
    }

    /** Ask the running service to probe or rediscover right away. */
    public static void checkNow(Context context) {
        if (!NativeBridgeBackendHolder.get(context).keepReady()) {
            return;
        }
        try {
            context.startForegroundService(new Intent(context, BridgeKeeperService.class)
                    .setAction(ACTION_CHECK));
        } catch (Throwable ignored) {
            // best effort
        }
    }

    /** Explicit user Stop / Forget: remove the notification and the service. */
    public static void stop(Context context) {
        try {
            context.stopService(new Intent(context, BridgeKeeperService.class));
        } catch (Throwable ignored) {
            // already stopped
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        io = Executors.newSingleThreadExecutor();
        ensureChannel();
        connectivity = getSystemService(ConnectivityManager.class);
        if (connectivity != null) {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    onNetworkChanged();
                }

                @Override
                public void onLost(Network network) {
                    onNetworkChanged();
                }
            };
            try {
                connectivity.registerDefaultNetworkCallback(networkCallback);
            } catch (Throwable ignored) {
                networkCallback = null;
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Always promote immediately: startForegroundService callers expect a foreground service, and
        // stopping without promoting can trip the FGS start timeout if consent changed in between.
        startForegroundCompat(buildNotification(notifiedState));
        NativeBridgeBackend bridge = NativeBridgeBackendHolder.get(this);
        if (!bridge.keepReady()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        int stored = parsePort(bridge.connectPort());
        if (candidatePort <= 0 && stored > 0) {
            candidatePort = stored;
        }
        requestCheck(0);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        stopDiscovery();
        if (connectivity != null && networkCallback != null) {
            try {
                connectivity.unregisterNetworkCallback(networkCallback);
            } catch (Throwable ignored) {
                // already unregistered
            }
        }
        networkCallback = null;
        if (io != null) {
            io.shutdownNow();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void onNetworkChanged() {
        main.post(() -> {
            if (destroyed) {
                return;
            }
            // adbd's advertised port changes with the network; rebrowse once the link settles.
            // NsdManager needs a moment to finish stopping the previous browse before a new one starts.
            if (discovery != null) {
                stopDiscovery();
                discoveryRestartPending = true;
                main.removeCallbacks(restartDiscoveryRunnable);
                main.postDelayed(restartDiscoveryRunnable, 1500);
            }
            requestCheck(1200);
        });
    }

    private void requestCheck(long delayMs) {
        main.removeCallbacks(checkRunnable);
        if (delayMs <= 0) {
            main.post(checkRunnable);
        } else {
            main.postDelayed(checkRunnable, delayMs);
        }
    }

    private void startCheck() {
        if (destroyed || !checking.compareAndSet(false, true)) {
            return;
        }
        io.execute(() -> {
            boolean alive;
            try {
                alive = checkOnIo();
            } catch (Throwable t) {
                alive = false;
            }
            checking.set(false);
            final boolean result = alive;
            main.post(() -> {
                if (destroyed) {
                    return;
                }
                NativeBridgeBackend bridge = NativeBridgeBackendHolder.get(this);
                if (!bridge.keepReady()) {
                    stopSelf();
                    return;
                }
                applyState(result);
                requestCheck(result ? ALIVE_POLL_MS : MISSING_POLL_MS);
            });
        });
    }

    /** Runs on the IO thread. */
    private boolean checkOnIo() {
        NativeBridgeBackend bridge = NativeBridgeBackendHolder.get(this);
        if (!bridge.keepReady()) {
            return false;
        }
        if (bridge.service() != null) {
            candidatePort = -1;
            return true;
        }
        if (candidatePort <= 0) {
            // Re-arm with the last known port: mDNS normally supplies the new one, but a surviving
            // adbd endpoint should still recover the helper even if discovery is slow.
            candidatePort = parsePort(bridge.connectPort());
        }
        int port = candidatePort;
        long now = SystemClock.elapsedRealtime();
        if (port > 0 && now - lastAttemptMs >= RECONNECT_RETRY_MS && connect(port)) {
            return true;
        }
        return bridge.service() != null;
    }

    private boolean connect(int port) {
        if (!connecting.compareAndSet(false, true)) {
            return false;
        }
        lastAttemptMs = SystemClock.elapsedRealtime();
        try {
            NativeBridgeBackend bridge = NativeBridgeBackendHolder.get(this);
            bridge.startHelperFromKeeper(port);
            candidatePort = -1;
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            connecting.set(false);
        }
    }

    private void applyState(boolean alive) {
        if (alive) {
            main.removeCallbacks(restartDiscoveryRunnable);
            discoveryRestartPending = false;
            stopDiscovery();
            notifyState(STATE_ALIVE);
            return;
        }
        startDiscovery();
        notifyState(STATE_MISSING);
    }

    private void startDiscovery() {
        if (discovery != null || destroyed || discoveryRestartPending) {
            return;
        }
        discovery = new BridgePortDiscovery(this, (type, host, port, ours) -> {
            if (ours && type.contains("connect") && port > 0) {
                candidatePort = port;
                lastAttemptMs = 0;
                requestCheck(0);
            }
        });
        discovery.startConnectOnly();
    }

    private void stopDiscovery() {
        if (discovery == null) {
            return;
        }
        discovery.stop();
        discovery = null;
    }

    private static int parsePort(String raw) {
        try {
            int port = Integer.parseInt(raw);
            return port > 0 && port <= 65535 ? port : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private void ensureChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Bridge status",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Keeps NetMode's helper reachable when Wireless debugging comes back");
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification(int state) {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent manual = new Intent(this, ManualModeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent manualPending = PendingIntent.getActivity(this, 1, manual,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title;
        String text;
        if (state == STATE_ALIVE) {
            title = "NetMode is ready";
            text = "Automatic 4G / 5G switching is available.";
        } else if (state == STATE_MISSING) {
            title = "NetMode waiting for Wireless debugging";
            text = "Change the mode in phone Settings now, or reconnect when Wireless debugging is on.";
        } else {
            title = "NetMode is keeping the bridge ready";
            text = "Checking the helper\u2026";
        }

        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_tile_setup),
                        "Change manually", manualPending).build())
                .build();
    }

    private void notifyState(int state) {
        if (state == notifiedState) {
            return;
        }
        notifiedState = state;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID, buildNotification(state));
            } catch (Throwable ignored) {
                // notification permission revoked or OEM restriction: the FGS still runs
            }
        }
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }
}
