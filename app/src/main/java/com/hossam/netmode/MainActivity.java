package com.hossam.netmode;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hossam.netmode.bridge.BridgeKeeperService;
import com.hossam.netmode.capability.CapabilityDetector;
import com.hossam.netmode.net.ApplyResult;
import com.hossam.netmode.net.BackendProbe;
import com.hossam.netmode.net.Backends;
import com.hossam.netmode.net.NetModes;
import com.hossam.netmode.net.NetworkModeManager;
import com.hossam.netmode.shizuku.ShizukuController;
import com.hossam.netmode.telephony.Subscriptions;
import com.hossam.netmode.telephony.TelephonyStateReader;
import com.hossam.netmode.ui.ManualModeActivity;
import com.hossam.netmode.ui.Palette;
import com.hossam.netmode.ui.SetupActivity;
import com.hossam.netmode.ui.Ui;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home screen for NetMode 0.3: pick 4G Only or 5G Auto, see what the phone is actually connected to,
 * and nothing else unless the user opens setup or advanced. The engine underneath is unchanged.
 */
public class MainActivity extends Activity implements ShizukuController.Listener {

    public static final String EXTRA_SETUP_REASON = "setup_reason";
    private static final int REQ_PHONE_STATE = 41;
    private static final int REFRESH_MS = 4000;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private ShizukuController shizuku;
    private Backends backends;
    private CapabilityDetector capability;
    private NetworkModeManager manager;
    private TelephonyStateReader telephony;

    private LinearLayout content;
    private Palette palette;

    private BackendProbe.Result probe;
    private Long mask;
    private String registered = "";
    private List<Subscriptions.Sim> sims = Collections.emptyList();
    private int targetSubId;
    private boolean busy;
    private Boolean pendingNr;
    private String message;
    private boolean messageIsError;
    private boolean resumed;
    private boolean explainOpen;
    private int bindTries;

    private final Runnable tick = () -> {
        if (resumed) {
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.noActionBar(this);
        backends = Backends.get(this);
        shizuku = backends.shizuku();
        shizuku.init(this);
        capability = new CapabilityDetector(this);
        manager = new NetworkModeManager(this, backends);
        telephony = new TelephonyStateReader(this);
        palette = Palette.of(this);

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

        shizuku.addListener(this);
        java.util.List<String> ask = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            ask.add(Manifest.permission.READ_PHONE_STATE);
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ask.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!ask.isEmpty()) {
            requestPermissions(ask.toArray(new String[0]), REQ_PHONE_STATE);
        }
        if (shizuku.isBinderAlive() && !shizuku.hasPermission()) {
            shizuku.requestPermission();
        }
        backends.bindAll();
        render();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        BridgeKeeperService.ensureStarted(this);
        backends.bindAll();
        refresh();
    }

    @Override
    protected void onPause() {
        resumed = false;
        main.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        shizuku.removeListener(this);
        io.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refresh();
    }

    @Override
    public void onShizukuStateChanged() {
        main.post(this::refresh);
    }

    // ---------------------------------------------------------------- state

    private void refresh() {
        io.execute(() -> {
            int subId = manager.targetSubId();
            BackendProbe.Result p = manager.probe(subId);
            Long readMask = null;
            if (p.ready()) {
                try {
                    readMask = manager.readAllowed(subId);
                } catch (Exception e) {
                    p = new BackendProbe.Result(BackendProbe.Status.READ_FAILED,
                            "the current setting could not be read", subId);
                }
            }
            String tech = telephony.registeredTech(subId);
            List<Subscriptions.Sim> list = manager.subscriptions().list();
            final BackendProbe.Result finalProbe = p;
            final Long finalMask = readMask;
            main.post(() -> {
                probe = finalProbe;
                mask = finalMask;
                bindTries = finalProbe.status == BackendProbe.Status.SERVICE_NOT_BOUND
                        ? Math.min(2, bindTries + 1) : 0;
                registered = tech == null ? "" : tech;
                sims = list;
                targetSubId = subId;
                render();
                main.removeCallbacks(tick);
                main.postDelayed(tick, REFRESH_MS);
            });
        });
    }

    private boolean ready() {
        return probe != null && probe.ready();
    }

    private void switchMode(boolean wantNr) {
        if (busy) {
            return;
        }
        busy = true;
        pendingNr = wantNr;
        message = null;
        render();
        io.execute(() -> {
            int subId = manager.targetSubId();
            String text;
            boolean error = false;
            try {
                ApplyResult r = manager.toggle(subId, wantNr);
                if (r.verified) {
                    text = (wantNr ? "5G Auto" : "4G Only") + " is on now.";
                } else if (r.noop) {
                    text = "Already on " + (wantNr ? "5G Auto" : "4G Only") + ".";
                } else {
                    text = "The phone did not accept the change. " + r.verdict();
                    error = true;
                }
            } catch (Exception e) {
                text = "Could not switch: " + describe(e);
                error = true;
            }
            final String outText = text;
            final boolean isError = error;
            main.post(() -> {
                busy = false;
                pendingNr = null;
                message = outText;
                messageIsError = isError;
                refresh();
            });
        });
    }

    private static String describe(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "please try again" : m;
    }

    // ---------------------------------------------------------------- rendering

    private String signature;

    private void render() {
        if (content == null) {
            return;
        }
        StringBuilder key = new StringBuilder();
        key.append(probe == null ? "null" : probe.status + ":" + probe.detail)
                .append('|').append(mask).append('|').append(registered).append('|').append(targetSubId)
                .append('|').append(busy).append('|').append(pendingNr).append('|').append(message)
                .append('|').append(messageIsError).append('|').append(explainOpen).append('|').append(bindTries)
                .append('|');
        for (Subscriptions.Sim sim : sims) {
            key.append(sim.subId).append(':').append(sim.shortLabel()).append(',');
        }
        if (key.toString().equals(signature)) {
            return;
        }
        signature = key.toString();
        draw();
    }

    private void draw() {
        palette = Palette.of(this);
        content.removeAllViews();
        content.addView(header());
        content.addView(Ui.gap(this, 18));
        content.addView(modeCard());
        content.addView(Ui.gap(this, 14));
        content.addView(liveCard());
        if (sims.size() > 1) {
            content.addView(Ui.gap(this, 14));
            content.addView(simCard());
        }
        if (probe != null && !ready()) {
            content.addView(Ui.gap(this, 14));
            content.addView(setupCard());
        }
        content.addView(Ui.gap(this, 10));
        content.addView(footer());
    }

    private View header() {
        LinearLayout row = Ui.row(this);
        LinearLayout titles = Ui.column(this);
        titles.addView(Ui.text(this, "NetMode", 30f, palette.onSurface, true));
        titles.addView(Ui.text(this, "Choose how this phone connects", 13f, palette.onSurfaceVariant, false));
        row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chip;
        if (probe == null) {
            chip = chip("Checking…", palette.primaryContainer, palette.onPrimaryContainer);
        } else if (busy) {
            chip = chip("Switching\u2026", palette.primaryContainer, palette.onPrimaryContainer);
        } else if (ready()) {
            chip = chip("Connected", palette.successContainer, palette.onSuccessContainer);
        } else if (backends.nativeBridge().hasPermission()) {
            chip = chip("Helper offline", palette.warningContainer, palette.onWarningContainer);
        } else {
            chip = chip("Setup needed", palette.warningContainer, palette.onWarningContainer);
        }
        row.addView(chip);
        return row;
    }

    private TextView chip(String label, int bg, int fg) {
        TextView t = Ui.text(this, label, 12f, fg, true);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        t.setBackground(Ui.fill(bg, this, 100));
        return t;
    }

    private View modeCard() {
        LinearLayout card = Ui.card(this, palette);
        card.addView(Ui.text(this, "CONNECTION MODE", 11f, palette.onSurfaceVariant, true));
        card.addView(Ui.gap(this, 10));

        LinearLayout selector = Ui.row(this);
        selector.setBackground(Ui.fill(palette.surfaceVariant, this, 22));
        int pad = Ui.dp(this, 4);
        selector.setPadding(pad, pad, pad, pad);
        selector.addView(modeOption("4G Only", false));
        selector.addView(gapH(4));
        selector.addView(modeOption("5G Auto", true));
        card.addView(selector, Ui.matchWrap());

        card.addView(Ui.gap(this, 12));
        card.addView(Ui.text(this, modeDescription(), 13f, palette.onSurfaceVariant, false));

        if (message != null) {
            card.addView(Ui.gap(this, 10));
            TextView m = Ui.text(this, message, 13f,
                    messageIsError ? palette.error : palette.success, true);
            card.addView(m);
        }
        return card;
    }

    private View gapH(float dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, dp), 1));
        return v;
    }

    private View modeOption(String title, boolean wantNr) {
        boolean current = mask != null && NetModes.nrAllowed(mask) == wantNr;
        boolean target = busy && pendingNr != null && pendingNr == wantNr;
        boolean highlighted = current || target;
        int fill = highlighted ? palette.primaryContainer : 0x00000000;
        int ink = highlighted ? palette.onPrimaryContainer : palette.onSurfaceVariant;

        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER);
        int vPad = Ui.dp(this, 14);
        box.setPadding(Ui.dp(this, 8), vPad, Ui.dp(this, 8), vPad);
        GradientDrawable shape = Ui.fill(fill, this, 18);
        Drawable bg = busy || current ? shape : Ui.pressable(shape, 0x33274B7E);
        box.setBackground(bg);
        box.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String label = busy && target ? "Switching\u2026" : title;
        TextView t = Ui.text(this, label, 15f, ink, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        box.setSelected(current);
        box.setContentDescription(title + (current ? ", selected" : ""));
        if (!busy && !current) {
            box.setClickable(true);
            box.setFocusable(true);
            box.setOnClickListener(v -> switchMode(wantNr));
        }
        return box;
    }

    private String modeDescription() {
        if (probe == null) {
            return "Checking the phone's current setting\u2026";
        }
        if (mask == null) {
            if (ready()) {
                return "Reading the phone's current setting\u2026";
            }
            if (backends.nativeBridge().hasPermission()) {
                return "The helper is not running. Reconnect when Wireless debugging is available, or "
                        + "change the mode in phone Settings now.";
            }
            return "NetMode needs a one-time setup before it can switch modes.";
        }
        if (NetModes.nrAllowed(mask)) {
            return "5G Auto lets the phone use 5G when it is available and fall back to 4G automatically.";
        }
        return "4G Only keeps the phone on 4G LTE. It uses less battery and runs cooler.";
    }

    private View liveCard() {
        LinearLayout card = Ui.card(this, palette);
        card.addView(Ui.text(this, "RIGHT NOW", 11f, palette.onSurfaceVariant, true));
        card.addView(Ui.gap(this, 10));
        card.addView(infoRow("Connected to", registeredLabel(), palette.onSurface));
        card.addView(Ui.gap(this, 8));
        card.addView(infoRow("Mode allowed", mask == null ? "\u2014" : friendlyMode(mask), palette.onSurface));

        String note = note();
        if (note != null) {
            card.addView(Ui.gap(this, 10));
            card.addView(Ui.text(this, note, 12.5f, palette.onSurfaceVariant, false));
        }
        return card;
    }

    private View infoRow(String label, String value, int valueColor) {
        LinearLayout row = Ui.row(this);
        TextView l = Ui.text(this, label, 14f, palette.onSurfaceVariant, false);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(this, value, 14f, valueColor, true));
        return row;
    }

    private String registeredLabel() {
        String t = registered == null ? "" : registered.toUpperCase();
        if (t.contains("NR")) {
            return "5G";
        }
        if (t.contains("LTE")) {
            return "4G LTE";
        }
        if (t.isEmpty() || t.contains("UNKNOWN") || t.contains("NO SERVICE")) {
            return "No connection";
        }
        return t;
    }

    private String friendlyMode(long bitmask) {
        if (NetModes.nrAllowed(bitmask)) {
            return "5G Auto";
        }
        return NetModes.hasLte(bitmask) ? "4G Only" : "Legacy only";
    }

    private String note() {
        if (mask == null || !ready()) {
            return null;
        }
        boolean nrAllowed = NetModes.nrAllowed(mask);
        String t = registered == null ? "" : registered.toUpperCase();
        boolean on5g = t.contains("NR");
        boolean on4g = t.contains("LTE");
        if (nrAllowed && on4g) {
            return "5G is allowed, but the phone is connected on 4G. Your carrier decides which network it registers on.";
        }
        if (nrAllowed && !on5g && !on4g && !t.isEmpty()) {
            return "5G is allowed. The phone is on " + t + " right now.";
        }
        return null;
    }

    private View simCard() {
        LinearLayout card = Ui.card(this, palette);
        card.addView(Ui.text(this, "SIM CARD", 11f, palette.onSurfaceVariant, true));
        card.addView(Ui.gap(this, 10));
        LinearLayout chips = Ui.row(this);
        for (Subscriptions.Sim sim : sims) {
            boolean selected = sim.subId == targetSubId;
            TextView c = Ui.text(this, sim.shortLabel(), 13f,
                    selected ? palette.onPrimaryContainer : palette.onSurfaceVariant, selected);
            int h = Ui.dp(this, 10);
            int v = Ui.dp(this, 8);
            c.setPadding(h, v, h, v);
            GradientDrawable shape = Ui.outline(
                    selected ? palette.primaryContainer : 0x00000000,
                    selected ? palette.primaryContainer : palette.outline, this, 100, 1);
            c.setBackground(selected ? shape : Ui.pressable(shape, 0x33274B7E));
            c.setClickable(true);
            c.setFocusable(true);
            c.setContentDescription(sim.shortLabel() + (selected ? ", selected" : ""));
            if (!selected) {
                c.setOnClickListener(v1 -> selectSim(sim.subId));
            }
            LinearLayout.LayoutParams lp = Ui.wrapWrap();
            lp.setMarginEnd(Ui.dp(this, 8));
            chips.addView(c, lp);
        }
        card.addView(chips);
        return card;
    }

    private void selectSim(int subId) {
        if (busy) {
            return;
        }
        manager.setTargetSubId(subId);
        message = null;
        refresh();
    }

    private View setupCard() {
        LinearLayout card = Ui.card(this, palette);
        card.setBackground(Ui.outline(palette.warningContainer, palette.warningContainer, this, 24, 1));

        boolean paired = backends.nativeBridge().hasPermission();
        card.addView(Ui.text(this, setupTitle(paired), 17f, palette.onWarningContainer, true));
        card.addView(Ui.gap(this, 6));
        card.addView(Ui.text(this, setupBody(paired), 13.5f, palette.onWarningContainer, false));
        card.addView(Ui.gap(this, 14));

        if (connecting()) {
            card.addView(Ui.text(this, "Connecting\u2026", 13f, palette.onWarningContainer, true));
        } else {
            card.addView(amberButton(paired ? "Reconnect" : "Set up",
                    () -> startActivity(new Intent(this, SetupActivity.class))));
            boolean canManual = probe != null
                    && probe.status != BackendProbe.Status.NO_TELEPHONY
                    && probe.status != BackendProbe.Status.NO_SUBSCRIPTION;
            if (canManual) {
                card.addView(Ui.gap(this, 4));
                card.addView(amberTextButton("Change in phone Settings", () ->
                        startActivity(new Intent(this, ManualModeActivity.class)
                                .putExtra(ManualModeActivity.EXTRA_REASON,
                                        probe == null ? "" : probe.detail))));
            }
        }

        if (explainOpen) {
            card.addView(Ui.gap(this, 12));
            card.addView(Ui.text(this,
                    "Android does not let a normal app change which networks the phone may use. "
                            + "NetMode asks you once to allow a small helper, started through the phone's own "
                            + "Wireless debugging switch in Developer options. Nothing is sent off the phone. "
                            + "A low-priority notification keeps the helper recoverable until you stop it in "
                            + "Advanced; the helper also exits after NetMode is uninstalled.",
                    13f, palette.onWarningContainer, false));
        }
        card.addView(Ui.gap(this, 8));
        TextView toggle = Ui.textButton(this, palette,
                explainOpen ? "Hide explanation" : "Why is this needed?", () -> {
                    explainOpen = !explainOpen;
                    render();
                });
        toggle.setTextColor(palette.onWarningContainer);
        card.addView(toggle);
        return card;
    }

    private View amberButton(String label, Runnable onClick) {
        TextView b = Ui.text(this, label, 15f, palette.warningContainer, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14));
        b.setBackground(Ui.pressable(Ui.fill(palette.warning, this, 18), 0x33FFFFFF));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onClick.run());
        b.setLayoutParams(Ui.matchWrap());
        return b;
    }

    private View amberTextButton(String label, Runnable onClick) {
        TextView b = Ui.text(this, label, 14f, palette.onWarningContainer, true);
        b.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    /** A stale helper port reads as "binding" forever; after two looks it is really disconnected. */
    private boolean connecting() {
        return probe != null && probe.status == BackendProbe.Status.SERVICE_NOT_BOUND && bindTries < 2;
    }

    private String setupTitle(boolean paired) {
        if (probe != null && probe.status == BackendProbe.Status.NO_TELEPHONY) {
            return "This phone has no mobile network";
        }
        if (probe != null && probe.status == BackendProbe.Status.NO_SUBSCRIPTION) {
            return "No SIM card found";
        }
        if (paired) {
            return backends.nativeBridge().keepReady() ? "Helper offline" : "Automatic reconnect is off";
        }
        return "Finish setup";
    }

    private String setupBody(boolean paired) {
        String extra = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_SETUP_REASON);
        if (probe != null && probe.status == BackendProbe.Status.NO_SUBSCRIPTION) {
            return "Insert an active SIM card, or allow phone access, then try again.";
        }
        if (probe != null && probe.status == BackendProbe.Status.NO_TELEPHONY) {
            return "NetMode can only switch network modes on a phone with a mobile connection.";
        }
        if (paired && !backends.nativeBridge().keepReady()) {
            return "The helper was stopped, so automatic reconnect is off. Tap Reconnect to start a "
                    + "fresh helper and turn it back on, or change the mode in phone Settings now.";
        }
        if (paired) {
            return "The helper is not running. It stops after a restart, and some phones also end it "
                    + "when Wireless debugging goes off. NetMode reconnects by itself once Wireless "
                    + "debugging is on; without Wi-Fi, change the mode in phone Settings now.";
        }
        if (extra != null && !extra.isEmpty()) {
            return "NetMode needs one quick setup before it can change your network mode. (" + extra + ")";
        }
        return "NetMode needs one quick setup before it can change your network mode.";
    }

    private View footer() {
        LinearLayout row = Ui.row(this);
        TextView adv = Ui.textButton(this, palette, "Advanced & diagnostics \u203A",
                () -> startActivity(new Intent(this, com.hossam.netmode.ui.AdvancedActivity.class)));
        row.addView(adv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(this, "v" + BuildConfig.VERSION_NAME, 12f, palette.onSurfaceVariant, false));
        return row;
    }
}
