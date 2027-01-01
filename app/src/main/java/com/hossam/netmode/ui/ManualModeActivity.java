package com.hossam.netmode.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.hossam.netmode.bridge.BridgeKeeperService;
import com.hossam.netmode.net.Backends;

import java.util.Locale;

/**
 * The always-available path when the helper is not running. It never tries to automate Settings:
 * it tells the user exactly where the phone's Network mode screen is and opens the right Settings
 * root. That works without Wi-Fi, root, or a privileged backend.
 */
public class ManualModeActivity extends Activity {

    public static final String EXTRA_REASON = "manual_reason";

    private Palette palette;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.noActionBar(this);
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        // State can change while setup or phone Settings is in front of us; rebuild so the notice and
        // button reflect the current keep-ready value instead of what was true when the screen opened.
        Backends.get(this).bindAll();
        content.removeAllViews();
        build(content);
    }

    private void build(LinearLayout content) {
        Backends backends = Backends.get(this);
        boolean paired = backends.nativeBridge().hasPermission();
        boolean keepReady = backends.nativeBridge().keepReady();
        boolean wifi = wifiConnected(this);

        content.addView(Ui.textButton(this, palette, "\u2039 Back", this::finish), Ui.wrapWrap());
        content.addView(Ui.text(this, "Change network mode", 26f, palette.onSurface, true));
        content.addView(Ui.gap(this, 6));
        content.addView(Ui.text(this,
                "Use the phone's own Settings for now. These steps work without Wi-Fi and without "
                        + "NetMode's helper.",
                14f, palette.onSurfaceVariant, false));
        content.addView(Ui.gap(this, 18));

        if (!wifi) {
            LinearLayout notice = Ui.card(this, palette);
            notice.setBackground(Ui.outline(palette.warningContainer, palette.warningContainer,
                    this, 24, 1));
            notice.addView(Ui.text(this, "You're not on Wi-Fi right now", 16f,
                    palette.onWarningContainer, true));
            notice.addView(Ui.gap(this, 6));
            notice.addView(Ui.text(this,
                    "Wireless debugging normally needs Wi-Fi to turn on, so automatic switching cannot "
                            + "reconnect here. Change the mode below now; NetMode reconnects by itself "
                            + "once Wireless debugging is available again.",
                    13.5f, palette.onWarningContainer, false));
            content.addView(notice);
            content.addView(Ui.gap(this, 12));
        } else if (paired && keepReady) {
            LinearLayout notice = Ui.card(this, palette);
            notice.addView(Ui.text(this, "Automatic reconnect is on", 15f, palette.primary, true));
            notice.addView(Ui.gap(this, 6));
            notice.addView(Ui.text(this,
                    "Turn on Wireless debugging in Developer options and NetMode will reconnect by "
                            + "itself. You do not need to pair again.",
                    13.5f, palette.onSurfaceVariant, false));
            content.addView(notice);
            content.addView(Ui.gap(this, 12));
        } else if (paired) {
            LinearLayout notice = Ui.card(this, palette);
            notice.addView(Ui.text(this, "Automatic reconnect is off", 15f, palette.onSurface, true));
            notice.addView(Ui.gap(this, 6));
            notice.addView(Ui.text(this,
                    "Automatic reconnect was stopped from NetMode. Open setup below and tap Connect "
                            + "to turn it back on when Wireless debugging is available.",
                    13.5f, palette.onSurfaceVariant, false));
            content.addView(notice);
            content.addView(Ui.gap(this, 12));
        }

        LinearLayout steps = Ui.card(this, palette);
        steps.addView(Ui.text(this, "STEP BY STEP", 11f, palette.onSurfaceVariant, true));
        steps.addView(Ui.gap(this, 10));
        steps.addView(Ui.text(this, oemLabel(), 17f, palette.onSurface, true));
        steps.addView(Ui.gap(this, 8));
        for (String line : stepsForDevice()) {
            TextView row = Ui.text(this, line, 14f, palette.onSurface, false);
            row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            steps.addView(row, Ui.matchWrap());
        }
        steps.addView(Ui.gap(this, 10));
        steps.addView(Ui.text(this,
                "The labels vary slightly by carrier and software build. NetMode cannot read or verify "
                        + "the mode after a manual change.",
                12.5f, palette.onSurfaceVariant, false));
        content.addView(steps);

        // Once automatic reconnect is back on, the notice above explains the state; an old
        // "why it is unavailable" detail from the launch intent would be stale.
        String reason = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_REASON);
        if (reason != null && !reason.trim().isEmpty() && !(paired && keepReady)) {
            content.addView(Ui.gap(this, 12));
            TextView detail = Ui.text(this, "Why automatic switching is unavailable: " + reason,
                    12.5f, palette.onSurfaceVariant, false);
            detail.setBackground(Ui.outline(palette.surface, palette.outline, this, 18, 1));
            int sp = Ui.dp(this, 14);
            detail.setPadding(sp, sp, sp, sp);
            content.addView(detail, Ui.matchWrap());
        }

        content.addView(Ui.gap(this, 18));
        content.addView(Ui.button(this, palette, "Open phone settings", true, this::openSystemSettings));
        content.addView(Ui.gap(this, 10));
        String reconnectLabel = !paired ? "Set up automatic switching"
                : keepReady ? "Try automatic reconnect" : "Turn automatic reconnect back on";
        content.addView(Ui.button(this, palette, reconnectLabel, false, this::openReconnect));
        content.addView(Ui.gap(this, 12));
        content.addView(Ui.text(this,
                "Automatic reconnect never turns Wireless debugging on. It only uses the port Android "
                        + "advertises once you turn it on.",
                12.5f, palette.onSurfaceVariant, false));
    }

    private static boolean wifiConnected(Context context) {
        try {
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm == null) {
                return false;
            }
            Network network = cm.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null : cm.getNetworkCapabilities(network);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isSamsung() {
        String maker = String.valueOf(Build.MANUFACTURER).toLowerCase(Locale.ROOT);
        String brand = String.valueOf(Build.BRAND).toLowerCase(Locale.ROOT);
        return maker.contains("samsung") || brand.contains("samsung");
    }

    private static boolean isOnePlusFamily() {
        String maker = String.valueOf(Build.MANUFACTURER).toLowerCase(Locale.ROOT);
        String brand = String.valueOf(Build.BRAND).toLowerCase(Locale.ROOT);
        return maker.contains("oneplus") || brand.contains("oneplus")
                || maker.contains("oppo") || brand.contains("oppo")
                || maker.contains("realme") || brand.contains("realme");
    }

    private static String oemLabel() {
        if (isSamsung()) {
            return "Samsung / One UI";
        }
        if (isOnePlusFamily()) {
            return "OnePlus / OxygenOS";
        }
        return "Android";
    }

    private static String[] stepsForDevice() {
        if (isSamsung()) {
            return new String[]{
                    "1. Open Settings \u2192 Connections \u2192 Mobile networks.",
                    "2. Tap Network mode.",
                    "3. Choose LTE/3G/2G for 4G, or 5G/LTE/3G/2G (auto connect) for 5G."
            };
        }
        if (isOnePlusFamily()) {
            return new String[]{
                    "1. Open Settings \u2192 Mobile network.",
                    "2. Select the SIM you use for mobile data.",
                    "3. Tap Preferred network type (called Network mode on some builds).",
                    "4. Choose LTE/4G for 4G, or 5G/4G auto for 5G."
            };
        }
        return new String[]{
                "1. Open Settings \u2192 Network & internet (or Connections).",
                "2. Open SIMs / Mobile network and select your SIM.",
                "3. Open Preferred network type or Network mode.",
                "4. Choose the 4G/LTE option for 4G, or the 5G/4G auto option for 5G."
        };
    }

    private void openSystemSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            return;
        } catch (Throwable ignored) {
            // try the generic Settings root below
        }
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        } catch (Throwable t) {
            Toast.makeText(this, "Open Settings manually.", Toast.LENGTH_SHORT).show();
        }
    }

    private void openReconnect() {
        BridgeKeeperService.checkNow(this);
        try {
            startActivity(new Intent(this, SetupActivity.class));
        } catch (Throwable t) {
            Toast.makeText(this, "Open NetMode and tap Reconnect.", Toast.LENGTH_SHORT).show();
        }
    }
}
