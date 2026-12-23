package com.hossam.netmode.net;

import android.telephony.TelephonyManager;

/**
 * AOSP bitmask model: every bit is {@code 1 << (networkType - 1)}.
 * Mode changes are expressed as *removing* or *adding* the NR bit on top of whatever the device
 * currently allows, so a carrier's own legacy set (TD-SCDMA, CDMA, ...) is never destroyed.
 */
public final class NetModes {

    public static final int REASON_USER = TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER;

    public static final long NR = TelephonyManager.NETWORK_TYPE_BITMASK_NR;
    public static final long LTE = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
    public static final long LTE_CA = TelephonyManager.NETWORK_TYPE_BITMASK_LTE_CA;
    public static final long GSM = TelephonyManager.NETWORK_TYPE_BITMASK_GSM;
    public static final long UMTS = TelephonyManager.NETWORK_TYPE_BITMASK_UMTS;

    private static final String[] NAMES = {
            "GPRS", "EDGE", "UMTS", "CDMA", "EVDO_0", "EVDO_A", "1xRTT", "HSDPA", "HSUPA", "HSPA",
            "IDEN", "EVDO_B", "LTE", "EHRPD", "HSPA+", "GSM", "TD_SCDMA", "IWLAN", "LTE_CA", "NR"
    };

    private NetModes() {
    }

    /** Toggle relative to whatever is allowed right now; never relative to a stored mask. */
    public static long toggle(long current, boolean wantNr) {
        return wantNr ? withNr(current) : withoutNr(current);
    }

    /** 4G mode: NR removed, every legacy fallback and the LTE carrier-aggregation bit preserved. */
    public static long withoutNr(long current) {
        long target = current & ~NR;
        if ((target & LTE) == 0) {
            target |= LTE;
        }
        return target;
    }

    /** 5G Auto: NR allowed alongside LTE and the device's normal fallbacks. */
    public static long withNr(long current) {
        return current | NR | LTE;
    }

    public static boolean nrAllowed(long bitmask) {
        return (bitmask & NR) != 0;
    }

    public static boolean isNrOnly(long bitmask) {
        return (bitmask & NR) != 0 && (bitmask & ~NR) == 0;
    }

    public static boolean hasLte(long bitmask) {
        return (bitmask & LTE) != 0;
    }

    public static String label(long bitmask) {
        if (bitmask == 0) {
            return "none";
        }
        if (nrAllowed(bitmask) && (bitmask & ~NR) == LTE) {
            return "NR + LTE";
        }
        if (nrAllowed(bitmask)) {
            return "5G allowed";
        }
        return hasLte(bitmask) ? "4G (NR disabled)" : "legacy only";
    }

    public static String names(long bitmask) {
        if (bitmask == 0) {
            return "(0)";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            if ((bitmask & (1L << i)) != 0) {
                if (sb.length() > 0) {
                    sb.append('|');
                }
                sb.append(NAMES[i]);
            }
        }
        return sb.append(" (0x").append(Long.toHexString(bitmask)).append(')').toString();
    }
}
