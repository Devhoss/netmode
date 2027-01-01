package com.hossam.netmode.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.hossam.netmode.bridge.BridgeKeeperService;
import com.hossam.netmode.bridge.BridgePairingNotifications;
import com.hossam.netmode.bridge.BridgePortDiscovery;
import com.hossam.netmode.bridge.NativeBridgeBackend;
import com.hossam.netmode.net.Backends;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Guided, plain-language setup for the one-time Wireless debugging permission. */
public class SetupActivity extends Activity {

    private static final long PAIR_WATCH_MS = 300_000;
    private static final long CONNECT_WATCH_MS = 20_000;
    private static final long STATE_POLL_MS = 1200;
    private static final int REQ_NOTIFICATIONS = 77;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private LinearLayout content;
    private Palette palette;
    private NativeBridgeBackend bridge;
    private BridgePortDiscovery watch;

    private boolean paired;
    private boolean devEnabled;
    private boolean working;
    private boolean needManualPort;
    private boolean pairing;
    private boolean done;
    private String status;
    private boolean statusIsError;

    private final Runnable statePoll = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) {
                return;
            }
            boolean now = bridge.hasPermission();
            if (now != paired) {
                paired = now;
                if (paired && !working) {
                    status = "This phone now trusts NetMode. You can continue.";
                    statusIsError = false;
                }
                render();
            }
            boolean dev = developerOptionsEnabled(SetupActivity.this);
            if (dev != devEnabled) {
                devEnabled = dev;
                render();
            }
            main.postDelayed(this, STATE_POLL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.noActionBar(this);
        palette = Palette.of(this);
        bridge = Backends.get(this).nativeBridge();
        paired = bridge.hasPermission();
        devEnabled = developerOptionsEnabled(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(palette.background);
        content = Ui.column(this);
        int p = Ui.dp(this, 20);
        content.setPadding(p, p, p, Ui.dp(this, 32));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        Ui.applyInsets(scroll);
        Ui.systemBars(this, palette);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.postDelayed(statePoll, STATE_POLL_MS);
        if ("NetMode is ready.".equals(status)) {
            done = true;
            render();
        }
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(statePoll);
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFICATIONS) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            status = "Notifications allowed.";
            statusIsError = false;
            startPairing();
        } else {
            status = "Notifications are blocked, so NetMode cannot show the code prompt. Allow them in "
                    + "Settings → Apps → NetMode → Notifications, then tap Pair this phone again.";
            statusIsError = true;
            render();
        }
    }

    @Override
    protected void onDestroy() {
        stopWatch();
        io.shutdownNow();
        super.onDestroy();
    }

    private void render() {
        if (content == null) {
            return;
        }
        palette = Palette.of(this);
        content.removeAllViews();

        TextView back = Ui.textButton(this, palette, "\u2039 Back", this::finish);
        content.addView(back, Ui.wrapWrap());
        content.addView(Ui.text(this, "Set up NetMode", 26f, palette.onSurface, true));
        content.addView(Ui.gap(this, 4));
        content.addView(Ui.text(this,
                "Three short steps. You only pair once \u2014 after a restart, turn Wireless debugging "
                        + "back on and NetMode reconnects by itself.",
                14f, palette.onSurfaceVariant, false));
        content.addView(Ui.gap(this, 18));

        LinearLayout step1 = stepCard("1", "Turn on Wireless debugging",
                devEnabled
                        ? "Turn on Wireless debugging in Developer options. Leave that screen open until step 3 "
                        + "is done."
                        : "Developer options are off on this phone. Open Settings \u2192 About phone \u2192 "
                        + "Software information and tap Build number seven times. Then come back here.",
                devEnabled ? "Open Developer options" : "Open About phone",
                devEnabled ? this::openDeveloperOptions : this::openAboutPhone);
        if (!devEnabled) {
            step1.addView(Ui.gap(this, 8));
            step1.addView(Ui.textButton(this, palette, "I've turned it on \u2014 check again",
                    this::checkDeveloperOptions));
        }
        content.addView(step1);

        content.addView(Ui.gap(this, 12));

        if (paired) {
            content.addView(stepCard("\u2713", "Paired", "This phone already trusts NetMode.", null, null));
        } else {
            content.addView(stepCard("2", "Pair this phone",
                "Tap Pair, then open \u201cPair device with pairing code\u201d on the Settings screen. "
                        + "NetMode posts a notification: pull it down, tap it, tap Enter code, type the six "
                        + "digits shown in Settings and tap Send.",
                pairing ? "Looking for the pairing window\u2026" : "Pair this phone",
                pairing ? null : this::startPairing));
        }

        content.addView(Ui.gap(this, 12));
        content.addView(stepCard("3", "Turn on control",
                "NetMode connects to the phone itself and finds the right port automatically.",
                done ? "Done" : (working ? "Connecting\u2026" : (paired ? "Connect" : "Connect")),
                done ? this::finish : (working ? null : this::connect)));
        if (needManualPort && !done && !working) {
            content.addView(Ui.gap(this, 8));
            content.addView(Ui.textButton(this, palette, "Enter the port shown in Settings", this::promptPort));
        }

        if (status != null) {
            content.addView(Ui.gap(this, 16));
            TextView s = Ui.text(this, status, 13.5f,
                    statusIsError ? palette.error : palette.onSurfaceVariant, false);
            s.setBackground(Ui.outline(
                    statusIsError ? palette.errorContainer : palette.surface,
                    statusIsError ? palette.errorContainer : palette.outline, this, 18, 1));
            int sp = Ui.dp(this, 14);
            s.setPadding(sp, sp, sp, sp);
            content.addView(s, Ui.matchWrap());
        }

        if (!done) {
            content.addView(Ui.gap(this, 8));
            content.addView(Ui.textButton(this, palette,
                    "Can't connect now? Change network mode in phone Settings",
                    this::openManualMode));
        }

        content.addView(Ui.gap(this, 18));
        content.addView(Ui.text(this, "Wireless debugging resets when the phone restarts. NetMode never turns it "
                + "on for you.", 12.5f, palette.onSurfaceVariant, false));

        if (paired && !needManualPort) {
            content.addView(Ui.textButton(this, palette, "Enter the connection port manually", this::promptPort));
        }
    }

    private void openManualMode() {
        startActivity(new Intent(this, ManualModeActivity.class));
    }

    private LinearLayout stepCard(String number, String title, String body, String action, Runnable onClick) {
        LinearLayout card = Ui.card(this, palette);
        LinearLayout head = Ui.row(this);

        TextView badge = Ui.text(this, number, 13f, palette.onPrimaryContainer, true);
        badge.setGravity(android.view.Gravity.CENTER);
        int size = Ui.dp(this, 26);
        badge.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        badge.setBackground(Ui.fill(palette.primaryContainer, this, 100));
        head.addView(badge);
        head.addView(gapH(10));
        head.addView(Ui.text(this, title, 16f, palette.onSurface, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);
        card.addView(Ui.gap(this, 8));
        card.addView(Ui.text(this, body, 13.5f, palette.onSurfaceVariant, false));

        if (action != null) {
            card.addView(Ui.gap(this, 14));
            if (onClick == null) {
                TextView waiting = Ui.text(this, action, 13f, palette.primary, true);
                card.addView(waiting);
            } else {
                card.addView(Ui.button(this, palette, action, false, onClick));
            }
        }
        return card;
    }

    private static boolean developerOptionsEnabled(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    private void openDeveloperOptions() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Exception e) {
            toast("Open Settings \u2192 Developer options manually.");
        }
    }

    private void openAboutPhone() {
        try {
            startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
        } catch (Exception e) {
            toast("Open Settings \u2192 About phone manually.");
        }
    }

    private void checkDeveloperOptions() {
        devEnabled = developerOptionsEnabled(this);
        status = devEnabled
                ? "Developer options are on. Now open Developer options and turn on Wireless debugging."
                : "Developer options are still off. Tap Build number seven times to unlock them.";
        statusIsError = !devEnabled;
        render();
    }

    private View gapH(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, dp), 1));
        return v;
    }

    // ---------------------------------------------------------------- pairing

    private void startPairing() {
        if (pairing) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            status = "Allow notifications so NetMode can ask you for the 6-digit pairing code.";
            statusIsError = true;
            render();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            return;
        }
        pairing = true;
        status = "Waiting for the pairing window in Settings\u2026";
        statusIsError = false;
        render();
        BridgePairingNotifications.showStatus(this, "Looking for the pairing port\u2026",
                "Keep Settings \u2192 Developer options \u2192 Wireless debugging \u2192 \u201cPair device with "
                        + "pairing code\u201d open. NetMode is listening for the port it advertises.", true);

        stopWatch();
        watch = new BridgePortDiscovery(this, (type, host, port, ours) -> {
            if (!ours) {
                return;
            }
            if (type.contains("pairing")) {
                main.post(() -> {
                    stopWatch();
                    pairing = false;
                    status = "When the code appears in Settings, pull down the NetMode notification, tap "
                            + "Enter code, type the six digits and tap Send.";
                    statusIsError = false;
                    BridgePairingNotifications.showCodeRequest(this, port);
                    render();
                });
            } else if (type.contains("connect")) {
                bridge.setConnectPort(String.valueOf(port));
            }
        });
        watch.start();
        main.postDelayed(() -> {
            if (pairing) {
                pairing = false;
                stopWatch();
                status = "No pairing window appeared. Open it in Settings and tap Pair again.";
                statusIsError = true;
                render();
            }
        }, PAIR_WATCH_MS);
    }

    // ---------------------------------------------------------------- connecting

    private void connect() {
        if (working) {
            return;
        }
        working = true;
        status = "Connecting to your phone\u2026";
        statusIsError = false;
        render();

        final String stored = bridge.connectPort();
        io.execute(() -> {
            String failure = null;
            if (!stored.isEmpty()) {
                try {
                    bridge.startHelper(Integer.parseInt(stored));
                    main.post(this::succeed);
                    return;
                } catch (Exception e) {
                    failure = e.getMessage();
                }
            }
            main.post(() -> {
                status = "Looking for the Wireless debugging port\u2026 keep the Wireless debugging screen "
                        + "open on the phone.";
                render();
                startConnectWatch();
            });
        });
    }

    private void startConnectWatch() {
        stopWatch();
        watch = new BridgePortDiscovery(this, (type, host, port, ours) -> {
            if (ours && type.contains("connect")) {
                main.post(() -> {
                    stopWatch();
                    bridge.setConnectPort(String.valueOf(port));
                    connectToPort(port);
                });
            }
        });
        watch.start();
        main.postDelayed(() -> {
            if (working) {
                stopWatch();
                working = false;
                needManualPort = true;
                status = "NetMode could not find the port automatically. Wireless debugging normally needs "
                        + "Wi-Fi to turn on. Open Settings → Developer options → Wireless debugging, read the "
                        + "number after the colon next to “IP address & Port” and enter it here, or use the "
                        + "manual Settings option below.";
                statusIsError = true;
                render();
            }
        }, CONNECT_WATCH_MS);
    }

    private void connectToPort(int port) {
        status = "Connecting to your phone\u2026";
        render();
        io.execute(() -> {
            try {
                bridge.startHelper(port);
                main.post(this::succeed);
            } catch (Exception e) {
                final String err = friendly(e);
                main.post(() -> {
                    working = false;
                    status = err;
                    statusIsError = true;
                    render();
                });
            }
        });
    }

    private void succeed() {
        working = false;
        done = true;
        paired = bridge.hasPermission();
        status = "NetMode is ready.";
        statusIsError = false;
        bridge.enableKeepReady();
        BridgeKeeperService.ensureStarted(this);
        render();
    }

    private static String friendly(Exception e) {
        String m = e.getMessage();
        if (m != null && m.contains("refused the connection")) {
            return "The phone refused the connection. Wireless debugging may be off, or the port changed \u2014 "
                    + "tap Connect to try again.";
        }
        return "Could not connect: " + (m == null || m.isEmpty() ? "please try again" : m);
    }

    private void promptPort() {
        EditText input = new EditText(this);
        input.setHint("e.g. 37421");
        input.setText(bridge.connectPort());
        new AlertDialog.Builder(this)
                .setTitle("Connection port")
                .setMessage("The port shown next to \u201cIP address & Port\u201d on the Wireless debugging "
                        + "screen \u2014 the number after the colon. This is not the 6-digit pairing code. "
                        + "Tap Connect afterwards.")
                .setView(input)
                .setPositiveButton("Save port", (d, w) -> {
                    String v = input.getText().toString().trim();
                    if (!v.isEmpty()) {
                        bridge.setConnectPort(v);
                        needManualPort = false;
                        status = "Connection port saved. Tap Connect.";
                        statusIsError = false;
                        render();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void stopWatch() {
        if (watch != null) {
            watch.stop();
            watch = null;
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
