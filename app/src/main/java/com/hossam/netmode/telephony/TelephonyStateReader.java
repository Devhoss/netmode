package com.hossam.netmode.telephony;

import android.content.Context;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.List;

/** Reads subscriptions and the network the device is *actually* registered on. */
public final class TelephonyStateReader {

    public static final class Sub {
        public final int subId;
        public final int slotIndex;
        public final String carrier;
        public final boolean embedded;

        Sub(int subId, int slotIndex, String carrier, boolean embedded) {
            this.subId = subId;
            this.slotIndex = slotIndex;
            this.carrier = carrier;
            this.embedded = embedded;
        }

        public String label() {
            String name = carrier == null || carrier.isEmpty() ? "SIM" : carrier;
            return "SIM " + (slotIndex + 1) + " · sub " + subId + " · " + name + (embedded ? " (eSIM)" : "");
        }
    }

    private final Context context;

    public TelephonyStateReader(Context context) {
        this.context = context.getApplicationContext();
    }

    public TelephonyManager telephony(int subId) {
        TelephonyManager base = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
        if (base == null) {
            return null;
        }
        return subId > 0 ? base.createForSubscriptionId(subId) : base;
    }

    public List<Sub> subscriptions() {
        List<Sub> out = new ArrayList<>();
        try {
            SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
            List<SubscriptionInfo> list = sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (list != null) {
                for (SubscriptionInfo info : list) {
                    CharSequence carrier = info.getCarrierName();
                    out.add(new Sub(info.getSubscriptionId(), info.getSimSlotIndex(),
                            carrier == null ? "" : carrier.toString(), info.isEmbedded()));
                }
            }
        } catch (SecurityException e) {
            // callers report "READ_PHONE_STATE missing" through an empty list
        }
        return out;
    }

    public int defaultDataSubId() {
        try {
            return SubscriptionManager.getDefaultDataSubscriptionId();
        } catch (Throwable t) {
            return SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        }
    }

    /** Registered data technology, i.e. reality - never the user's preference. */
    public String registeredTech(int subId) {
        TelephonyManager tm = telephony(subId);
        if (tm == null) {
            return "n/a";
        }
        try {
            int data = tm.getDataNetworkType();
            int voice = tm.getVoiceNetworkType();
            String dataName = RadioTech.name(data);
            String voiceName = RadioTech.name(voice);
            return "data " + dataName + " / voice " + voiceName;
        } catch (SecurityException e) {
            return "n/a (READ_PHONE_STATE denied)";
        } catch (Throwable t) {
            return "n/a (" + t.getClass().getSimpleName() + ")";
        }
    }

    public boolean dataEnabled(int subId) {
        TelephonyManager tm = telephony(subId);
        try {
            return tm != null && tm.isDataEnabled();
        } catch (Throwable t) {
            return false;
        }
    }
}
