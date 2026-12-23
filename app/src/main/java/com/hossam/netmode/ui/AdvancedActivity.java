package com.hossam.netmode.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.hossam.netmode.capability.CapabilityDetector;
import com.hossam.netmode.diag.DiagnosticsReport;
import com.hossam.netmode.net.ApplyResult;
import com.hossam.netmode.net.Backends;
import com.hossam.netmode.net.NetModes;
import com.hossam.netmode.net.NetworkModeManager;
import com.hossam.netmode.shizuku.ShizukuController;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Everything a technical user might need, kept off the home screen. */
public class AdvancedActivity extends Activity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private Backends backends;
    private ShizukuController shizuku;
    private CapabilityDetector capability;
    private NetworkModeManager manager;

    private LinearLayout content;
    private Palette palette;
    private TextView reportView;
    private TextView resultView;
    private String lastResult = "Nothing done yet.";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.noActionBar(this);
        palette = Palette.of(this);
        backends = Backends.get(this);
        shizuku = backends.shizuku();
        shizuku.init(this);
        capability = new CapabilityDetector(this);
        manager = new NetworkModeManager(this, backends);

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
        build();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void build() {
        content.removeAllViews();
        content.addView(Ui.textButton(this, palette, "\u2039 Back", this::finish), Ui.wrapWrap());
        content.addView(Ui.text(this, "Advanced", 26f, palette.onSurface, true));
        content.addView(Ui.gap(this, 4));
        content.addView(Ui.text(this,
                "Recovery, diagnostics and the connection details. Normal use does not need anything here.",
                14f, palette.onSurfaceVariant, false));
        content.addView(Ui.gap(this, 18));

        content.addView(recoveryCard());
        content.addView(Ui.gap(this, 12));
        content.addView(connectionCard());
        content.addView(Ui.gap(this, 12));
        content.addView(diagnosticsCard());
    }

    private View recoveryCard() {
        LinearLayout card = Ui.card(this, palette);
        card.addView(Ui.text(this, "RECOVERY", 11f, palette.onSurfaceVariant, true));
        card.addView(Ui.gap(this, 10));
        card.addView(Ui.text(this,
                "NetMode remembers the setting your phone had before its first change. Restoring puts that back.",
                13.5f, palette.onSurfaceVariant, false));
        card.addView(Ui.gap(this, 12));
        card.addView(Ui.button(this, palette, "Restore original preference", false, this::restore));
        card.addView(Ui.gap(this, 8));
        card.addView(Ui.textButton(this, palette, "Save the current setting as the original", this::recapture));
        card.addView(Ui.textButton(this, palette, "Forget the original preference", this::reset));
        return card;
    }

    private View connectionCard() {
        LinearLayout card = Ui.card(this, palette);
        card.addView(Ui.text(this, "CONNECTION", 11f, palette.onSurfaceVariant, true));
        card.addView(Ui.gap(this, 10));
        card.addView(Ui.textButton(this, palette, "Stop the NetMode helper", this::stopHelper));
        card.addView(Ui.textButton(this, palette, "Allow NetMode in Shizuku", this::authorize));
        card.addView(Ui.textButton(this, palette, "Forget pairing on this phone", this::forget));
        card.addView(Ui.textButton(this, palette, "Open the phone's network settings",
                this::openSystemNetworkMode));
        return card;
    }

    private View diagnosticsCard() {
        LinearLayout card = Ui.card(this, palette);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, "DIAGNOSTICS", 11f, palette.onSurfaceVariant, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.textButton(this, palette, "Refresh", this::refresh));
        card.addView(head);
        card.addView(Ui.gap(this, 10));

        resultView = Ui.text(this, lastResult, 12.5f, palette.onSurfaceVariant, false);
        card.addView(resultView);
        card.addView(Ui.gap(this, 10));

        reportView = new TextView(this);
        reportView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        reportView.setTypeface(Typeface.MONOSPACE);
        reportView.setTextColor(palette.onSurface);
        reportView.setTextIsSelectable(true);
        reportView.setLineSpacing(0f, 1.15f);
        card.addView(reportView);
        card.addView(Ui.gap(this, 12));
        card.addView(Ui.button(this, palette, "Copy report", false, this::copyReport));
        return card;
    }

    private void refresh() {
        io.execute(() -> {
            int subId = manager.targetSubId();
            final String text = DiagnosticsReport.build(this, backends, manager, capability, lastResult);
            main.post(() -> {
                if (reportView != null) {
                    reportView.setText(text);
                }
            });
        });
    }

    private void publish(String outcome) {
        lastResult = outcome;
        main.post(() -> {
            if (resultView != null) {
                resultView.setText(outcome);
            }
            refresh();
        });
    }

    private void restore() {
        io.execute(() -> {
            int subId = manager.targetSubId();
            String outcome;
            try {
                ApplyResult r = manager.restore(subId);
                outcome = "Restore on SIM " + subId + ": " + r.verdict()
                        + ". Preference is now " + NetModes.names(r.after) + ".";
            } catch (Exception e) {
                outcome = "Restore refused: " + e.getMessage();
            }
            publish(outcome);
        });
    }

    private void recapture() {
        io.execute(() -> {
            int subId = manager.targetSubId();
            String outcome;
            try {
                manager.recaptureBaseline(subId);
                outcome = "Saved " + NetModes.names(manager.readAllowed(subId))
                        + " as the original preference for SIM " + subId + ".";
            } catch (Exception e) {
                outcome = "Could not save the current preference: " + e.getMessage();
            }
            publish(outcome);
        });
    }

    private void reset() {
        confirm("Forget the original preference?",
                "NetMode will no longer be able to restore the setting your phone had before. A new one is "
                        + "saved the next time you switch.",
                "Forget", () -> io.execute(() -> {
                    manager.resetBaseline(manager.targetSubId());
                    publish("Original preference forgotten.");
                }));
    }

    private void stopHelper() {
        io.execute(() -> {
            backends.nativeBridge().stopHelper();
            publish("NetMode helper stopped.");
        });
    }

    private void authorize() {
        if (shizuku.isBinderAlive()) {
            shizuku.requestPermission();
            publish("Shizuku permission requested.");
        } else {
            publish("Shizuku is not running on this phone.");
        }
    }

    private void forget() {
        confirm("Forget the pairing?",
                "NetMode will ask you to pair again. Remove \u201cNetMode\u201d in Settings \u2192 Developer "
                        + "options \u2192 Wireless debugging \u2192 Paired devices as well.",
                "Forget", () -> io.execute(() -> {
                    backends.nativeBridge().forget();
                    publish("Pairing forgotten.");
                }));
    }

    private void openSystemNetworkMode() {
        try {
            startActivity(new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            } catch (Exception again) {
                toast("Open Settings manually.");
            }
        }
    }

    private void confirm(String title, String body, String positive, Runnable action) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton(positive, (d, w) -> action.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void copyReport() {
        if (reportView == null) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("NetMode report", reportView.getText()));
            toast("Report copied.");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
