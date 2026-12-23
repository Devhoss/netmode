package com.hossam.netmode.capability;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.TelephonyManager;

import java.util.Locale;

/**
 * Describes what this specific phone can do. Nothing here branches into OEM control paths: OEM
 * differences surface as capability flags and, only after a failed probe, as setup guidance.
 */
public final class CapabilityDetector {

    private final Context context;

    public CapabilityDetector(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean hasTelephony() {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    /** API 33+ exposes the allowed-network-types getter publicly; older builds do not. */
    public boolean supportsReadablePreference() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    public String oem() {
        return Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.ROOT);
    }

    public boolean isColorOsFamily() {
        String oem = oem();
        return oem.contains("oneplus") || oem.contains("oppo") || oem.contains("realme");
    }

    public String deviceLine() {
        return Build.MANUFACTURER + " " + Build.MODEL
                + " (device=" + Build.DEVICE + ", hardware=" + Build.HARDWARE + ")";
    }

    public String osLine() {
        return "Android " + Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT
                + " · build " + Build.DISPLAY
                + " · patch " + (Build.VERSION.SECURITY_PATCH.isEmpty() ? "?" : Build.VERSION.SECURITY_PATCH);
    }

    /**
     * Shown only after the live probe proved that the shell identity was refused. Never shown as a
     * precondition, and it says plainly what the setting does and does not do.
     */
    public String setupGuidance() {
        if (isColorOsFamily()) {
            return "The probe just failed: this phone's shell identity does not hold MODIFY_PHONE_STATE.\n"
                    + "On ColorOS/OxygenOS that is caused by permission monitoring, which keeps adb's\n"
                    + "permission set trimmed.\n"
                    + "\n"
                    + "Settings → System → Developer options → \"Permission monitoring\" (older builds),\n"
                    + "or \"Disable system optimisation\" (OxygenOS 16/16.1+, English UI only).\n"
                    + "Then restart Shizuku and tap Refresh.\n"
                    + "\n"
                    + "What that switch does: it lets tools running over adb change app permissions without\n"
                    + "a prompt. Turning it off therefore removes a protection - leave it off only while you\n"
                    + "are using NetMode, and switch it back afterwards. It grants no root, installs nothing,\n"
                    + "and does not by itself give this app any permission.";
        }
        if (oem().contains("samsung")) {
            return "The probe just failed on a Samsung build that normally allows this. Start Shizuku\n"
                    + "(it stops on every reboot) and tap Refresh; if it still fails, the shell on this\n"
                    + "firmware does not hold MODIFY_PHONE_STATE and direct switching is not possible here.";
        }
        return "The probe just failed: the shell identity on this build does not hold MODIFY_PHONE_STATE,\n"
                + "so direct switching is not available. Use \"Open system network mode\" and send the\n"
                + "diagnostic block.\n"
                + "\n"
                + "Do not change unrelated developer or OEM settings looking for a fix: only a shell\n"
                + "permission problem needs one, and the probe reports that explicitly.";
    }
}
