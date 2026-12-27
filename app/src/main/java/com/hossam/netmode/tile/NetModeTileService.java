package com.hossam.netmode.tile;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import com.hossam.netmode.MainActivity;
import com.hossam.netmode.R;
import com.hossam.netmode.bridge.BridgePortDiscovery;
import com.hossam.netmode.net.ApplyResult;
import com.hossam.netmode.net.BackendProbe;
import com.hossam.netmode.net.NetModes;
import com.hossam.netmode.net.NetworkModeManager;
import com.hossam.netmode.net.Backends;
import com.hossam.netmode.shizuku.ShizukuController;
import com.hossam.netmode.telephony.Subscriptions;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Quick Settings tile.
 * <p>
 * Android publishes no event for "the allowed-network preference changed", so the tile re-reads live
 * state every time the shade opens ({@link #onStartListening()}) and after every switch of ours. It
 * never paints from a cached mask and never shows the requested mode before the readback proved it.
 * <p>
 * Setup-needed states stay tappable on purpose: a tap opens the app with the reason, which is the only
 * useful action when the shell cannot be used.
 */
public class NetModeTileService extends TileService {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final long BIND_WAIT_MS = 2500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ShizukuController.Listener shizukuListener = this::refresh;
    private volatile boolean busy;
    private BridgePortDiscovery watch;
    private volatile boolean reconnecting;

    @Override
    public void onStartListening() {
        ShizukuController.get().init(this);
        ShizukuController.get().addListener(shizukuListener);
        Backends.get(this).bindAll();
        refresh();
        watchForHelper();
    }

    @Override
    public void onStopListening() {
        ShizukuController.get().removeListener(shizukuListener);
        stopWatching();
    }

    /**
     * Wireless debugging is on but the helper process is gone (ColorOS and friends kill it when it is
     * switched off): adbd advertises its port, so start a fresh helper without sending the user to the
     * app. Nothing here ever turns Wireless debugging on.
     */
    private void watchForHelper() {
        if (watch != null || !Backends.get(this).nativeBridge().hasPermission()) {
            return;
        }
        watch = new BridgePortDiscovery(this, (type, host, port, ours) -> {
            if (ours && type.contains("connect")) {
                IO.execute(() -> reconnectIfDown(port));
            }
        });
        watch.start();
    }

    private void stopWatching() {
        if (watch == null) {
            return;
        }
        watch.stop();
        watch = null;
    }

    private void reconnectIfDown(int port) {
        if (busy || reconnecting) {
            return;
        }
        Backends backends = Backends.get(this);
        if (backends.nativeBridge().service() != null) {
            return;
        }
        reconnecting = true;
        try {
            backends.nativeBridge().setConnectPort(String.valueOf(port));
            backends.nativeBridge().startHelper(port);
        } catch (Exception ignored) {
            // the tile stays in its setup state and a tap still opens the app
        } finally {
            reconnecting = false;
        }
        refresh();
    }

    @Override
    public void onClick() {
        if (busy) {
            return;
        }
        busy = true;
        IO.execute(() -> {
            NetworkModeManager manager = manager();
            int subId = manager.targetSubId();
            BackendProbe.Result probe = manager.probe(subId);
            if (probe.status == BackendProbe.Status.SERVICE_NOT_BOUND) {
                probe = waitForBind(manager, subId);
            }
            if (!probe.ready()) {
                busy = false;
                final BackendProbe.Result finalProbe = probe;
                main.post(() -> openSetup(finalProbe));
                return;
            }
            final BackupHolder holder = new BackupHolder();
            try {
                long current = manager.readAllowed(subId);
                holder.wantNr = !NetModes.nrAllowed(current);
                updateBusyLabel(holder.wantNr);
                holder.result = manager.toggle(subId, holder.wantNr);
            } catch (Exception e) {
                busy = false;
                main.post(() -> {
                    toast("Switch failed: " + e.getMessage());
                    refresh();
                });
                return;
            }
            busy = false;
            final ApplyResult result = holder.result;
            main.post(() -> {
                toast(result.verified ? result.verdict()
                        : "Not applied: " + result.verdict());
                refresh();
            });
        });
    }

    private static final class BackupHolder {
        boolean wantNr;
        ApplyResult result;
    }

    private BackendProbe.Result waitForBind(NetworkModeManager manager, int subId) {
        long deadline = System.currentTimeMillis() + BIND_WAIT_MS;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            Backends.get(this).bindAll();
            BackendProbe.Result probe = manager.probe(subId);
            if (probe.status != BackendProbe.Status.SERVICE_NOT_BOUND) {
                return probe;
            }
        }
        return manager.probe(subId);
    }

    private NetworkModeManager manager() {
        return new NetworkModeManager(this, Backends.get(this));
    }

    private void refresh() {
        IO.execute(() -> {
            NetworkModeManager manager = manager();
            int subId = manager.targetSubId();
            BackendProbe.Result probe = manager.probe(subId);
            if (probe.status == BackendProbe.Status.SERVICE_NOT_BOUND) {
                probe = waitForBind(manager, subId);
            }
            Subscriptions.Sim sim = manager.subscriptions().byId(subId);
            Long mask = null;
            if (probe.ready()) {
                try {
                    mask = manager.readAllowed(subId);
                } catch (Exception ignored) {
                    probe = new BackendProbe.Result(BackendProbe.Status.READ_FAILED,
                            "preference read failed", subId);
                }
            }
            final BackendProbe.Result finalProbe = probe;
            final Long finalMask = mask;
            final Subscriptions.Sim finalSim = sim;
            main.post(() -> render(finalProbe, finalMask, finalSim));
        });
    }

    private void render(BackendProbe.Result probe, Long mask, Subscriptions.Sim sim) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        if (busy) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setLabel("Switching…");
            tile.setSubtitle(null);
            tile.updateTile();
            return;
        }
        if (!probe.ready() || mask == null) {
            // Tappable on purpose: the tap opens the app with the exact reason.
            tile.setState(probe.status == BackendProbe.Status.NO_TELEPHONY
                    || probe.status == BackendProbe.Status.NO_SUBSCRIPTION
                    ? Tile.STATE_UNAVAILABLE : Tile.STATE_INACTIVE);
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_tile_setup));
            tile.setLabel("Setup needed");
            tile.setSubtitle(probe.shortText());
            tile.setContentDescription("NetMode needs attention: " + probe.detail);
            tile.updateTile();
            return;
        }
        boolean nrAllowed = NetModes.nrAllowed(mask);
        tile.setState(nrAllowed ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setIcon(Icon.createWithResource(this,
                nrAllowed ? R.drawable.ic_tile_5g : R.drawable.ic_tile_4g));
        tile.setLabel(nrAllowed ? "5G Auto" : "4G Only");
        tile.setSubtitle(sim == null ? "sub " + probe.subId : sim.shortLabel());
        tile.setContentDescription((nrAllowed ? "5G allowed" : "4G, NR disabled")
                + (sim == null ? "" : " on " + sim.shortLabel()));
        tile.updateTile();
    }

    private void updateBusyLabel(boolean wantNr) {
        main.post(() -> {
            Tile tile = getQsTile();
            if (tile == null) {
                return;
            }
            tile.setLabel(wantNr ? "Enabling 5G…" : "Switching to 4G…");
            tile.updateTile();
        });
    }

    private void openSetup(BackendProbe.Result probe) {
        Intent intent = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_SETUP_REASON, probe.detail)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (Exception e) {
            toast("NetMode: " + probe.shortText());
        }
        refresh();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
