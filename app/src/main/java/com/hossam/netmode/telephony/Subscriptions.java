package com.hossam.netmode.telephony;

import android.content.Context;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.List;

/** Live subscription inventory. Nothing is cached: SIMs get removed, swapped and re-mapped. */
public final class Subscriptions {

    public static final class Sim {
        public final int subId;
        public final int slot;
        public final String carrier;
        public final String mccMnc;
        public final boolean embedded;

        Sim(int subId, int slot, String carrier, String mccMnc, boolean embedded) {
            this.subId = subId;
            this.slot = slot;
            this.carrier = carrier;
            this.mccMnc = mccMnc;
            this.embedded = embedded;
        }

        /**
         * Identity of the SIM *in that slot*, used to refuse a restore when the card changed.
         * Subscription ids are re-assigned on SIM swap and reboot, so they are not identity.
         */
        public String identity() {
            return slot + "|" + carrier + "|" + mccMnc;
        }

        public String shortLabel() {
            String name = carrier == null || carrier.isEmpty() ? "SIM" : carrier;
            return "SIM " + (slot + 1) + " · " + name + (embedded ? " (eSIM)" : "");
        }

        public String detailLabel() {
            return shortLabel() + " · sub " + subId + " · " + (mccMnc == null ? "mcc/mnc ?" : mccMnc);
        }
    }

    private final Context context;

    public Subscriptions(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean hasTelephony() {
        TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
        return tm != null;
    }

    public List<Sim> list() {
        List<Sim> out = new ArrayList<>();
        try {
            SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
            List<SubscriptionInfo> infos = sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (infos == null) {
                return out;
            }
            for (SubscriptionInfo info : infos) {
                CharSequence carrier = info.getCarrierName();
                String mccMnc = null;
                try {
                    String mcc = info.getMccString();
                    String mnc = info.getMncString();
                    if (mcc != null && mnc != null) {
                        mccMnc = mcc + mnc;
                    }
                } catch (Throwable ignored) {
                    // some builds hide mcc/mnc; identity still works from slot + carrier
                }
                out.add(new Sim(info.getSubscriptionId(), info.getSimSlotIndex(),
                        carrier == null ? "" : carrier.toString(), mccMnc, info.isEmbedded()));
            }
        } catch (SecurityException ignored) {
            // caller reports "READ_PHONE_STATE missing" through an empty list
        }
        return out;
    }

    public Sim byId(int subId) {
        for (Sim sim : list()) {
            if (sim.subId == subId) {
                return sim;
            }
        }
        return null;
    }

    public int defaultDataSubId() {
        try {
            return SubscriptionManager.getDefaultDataSubscriptionId();
        } catch (Throwable t) {
            return SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        }
    }
}
