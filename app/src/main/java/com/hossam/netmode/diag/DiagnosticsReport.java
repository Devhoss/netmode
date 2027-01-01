package com.hossam.netmode.diag;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import com.hossam.netmode.capability.CapabilityDetector;
import com.hossam.netmode.net.BackendProbe;
import com.hossam.netmode.net.NetModes;
import com.hossam.netmode.net.NetworkModeManager;
import com.hossam.netmode.net.Backends;
import com.hossam.netmode.net.NetBackend;
import com.hossam.netmode.store.BaselineStore;
import com.hossam.netmode.telephony.RadioTech;
import com.hossam.netmode.telephony.Subscriptions;
import com.hossam.netmode.telephony.TelephonyStateReader;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The copy-paste diagnostic block. Deliberately excludes phone numbers, IMSI/ICCID/IMEI and any
 * free text the user typed: device, OS, SIM slots, subscription ids, bitmasks and radio technology
 * only.
 */
public final class DiagnosticsReport {

    private DiagnosticsReport() {
    }

    public static String build(Context context, NetBackend backend,
                               NetworkModeManager manager, CapabilityDetector capability,
                               String lastResult) {
        Backends backends = Backends.get(context);
        String activeBackend = backends.name();
        TelephonyStateReader reader = new TelephonyStateReader(context);
        Subscriptions subscriptions = manager.subscriptions();
        BaselineStore baselines = manager.baselines();
        int targetSub = manager.targetSubId();
        BackendProbe.Result probe = manager.probe(targetSub);

        StringBuilder sb = new StringBuilder();
        sb.append("NetMode ").append(versionName(context)).append("  ·  universal 4G/5G switch\n");
        sb.append("device    : ").append(capability.deviceLine()).append('\n');
        sb.append("os        : ").append(capability.osLine()).append('\n');
        sb.append("backend   : ").append(activeBackend == null ? "none available" : activeBackend)
                .append("  ·  ").append(backends.nativeBridge().state())
                .append("  ·  ").append(backends.shizuku().state()).append('\n');
        sb.append("auto      : ")
                .append(backends.nativeBridge().keepReady() ? "on" : "off").append("\n");
        sb.append("shellUid  : ").append(backend.shellUid()).append("  (2000 = adb/shell, 0 = root)\n");
        sb.append("readPhone : ")
                .append(context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                        == PackageManager.PERMISSION_GRANTED ? "granted" : "denied").append('\n');
        sb.append("telephony : ").append(capability.hasTelephony() ? "present" : "absent")
                .append(" · allowed-network-types API: ")
                .append(capability.supportsReadablePreference() ? "available" : "unavailable").append('\n');
        sb.append("probe     : ").append(probe.status).append(" — ").append(probe.detail).append('\n');

        String serviceInfo = "n/a";
        try {
            if (backend.service() != null) {
                serviceInfo = backend.service().getServiceInfo();
            }
        } catch (Exception e) {
            serviceInfo = "error: " + e.getMessage();
        }
        sb.append("service   : ").append(serviceInfo).append('\n');

        List<Subscriptions.Sim> sims = subscriptions.list();
        sb.append("subs      : ").append(sims.size())
                .append(" · default data sub ").append(subscriptions.defaultDataSubId()).append('\n');
        for (Subscriptions.Sim sim : sims) {
            sb.append('\n').append(sim.detailLabel());
            if (sim.subId == targetSub) {
                sb.append("   <- target");
            }
            sb.append('\n');
            String preference;
            try {
                long allowed = manager.readAllowed(sim.subId);
                preference = NetModes.label(allowed) + " · " + NetModes.names(allowed);
            } catch (Exception e) {
                String cause;
                if (backend.service() == null) {
                    cause = "no backend is serving — this app's own process lacks MODIFY_PHONE_STATE";
                } else if (e instanceof SecurityException) {
                    cause = "SecurityException — the shell identity lacks MODIFY_PHONE_STATE on this build";
                } else {
                    cause = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                preference = "unreadable (" + cause + ")";
            }
            sb.append("  preference : ").append(preference).append('\n');
            sb.append("  registered : ").append(reader.registeredTech(sim.subId)).append('\n');
            BaselineStore.Baseline baseline = baselines.get(sim.subId);
            BaselineStore.Validity validity = baselines.validate(baseline, sim);
            String baselineText;
            if (baseline == null) {
                baselineText = "none captured";
            } else {
                baselineText = NetModes.names(baseline.mask)
                        + " · saved " + timestamp(baseline.savedAtMs)
                        + " · " + validity;
            }
            sb.append("  baseline   : ").append(baselineText).append('\n');
        }

        sb.append("\nwrites affect only the target SIM. 4G = current mask minus NR; 5G auto = current "
                + "mask plus NR; every other bit is preserved.\n");
        sb.append("\nlastResult:\n  ").append(lastResult.replace("\n", "\n  ")).append('\n');
        return sb.toString();
    }

    private static String timestamp(long ms) {
        if (ms <= 0) {
            return "?";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ms));
    }

    private static String versionName(Context context) {
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }
}
