package com.hossam.netmode.store;

import android.content.Context;
import android.content.SharedPreferences;

import com.hossam.netmode.telephony.Subscriptions;

/**
 * Remembers the network preference a SIM had before NetMode first touched it, so it can be put back.
 * <p>
 * A baseline is bound to the SIM identity (slot + carrier + mcc/mnc), not just to a subscription id:
 * ids are recycled when cards are swapped or the device reboots, and restoring a stranger's mask onto
 * a new card would be worse than doing nothing.
 */
public final class BaselineStore {

    public static final class Baseline {
        public final int subId;
        public final String identity;
        public final long mask;
        public final long savedAtMs;

        Baseline(int subId, String identity, long mask, long savedAtMs) {
            this.subId = subId;
            this.identity = identity;
            this.mask = mask;
            this.savedAtMs = savedAtMs;
        }
    }

    public enum Validity {
        OK,
        NO_BASELINE,
        SIM_REPLACED,
        SUBSCRIPTION_MISSING
    }

    private final SharedPreferences prefs;

    public BaselineStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences("netmode", Context.MODE_PRIVATE);
    }

    public Baseline get(int subId) {
        long mask = prefs.getLong("baseline_mask_" + subId, -1L);
        String identity = prefs.getString("baseline_identity_" + subId, null);
        if (mask <= 0 || identity == null) {
            return null;
        }
        return new Baseline(subId, identity, mask, prefs.getLong("baseline_time_" + subId, 0L));
    }

    /** Snapshot the pre-change value, unless we already hold one for this exact SIM. */
    public void captureIfNeeded(int subId, Subscriptions.Sim sim, long mask) {
        Baseline existing = get(subId);
        if (existing != null && existing.identity.equals(sim.identity())) {
            return;
        }
        save(subId, sim, mask);
    }

    public void save(int subId, Subscriptions.Sim sim, long mask) {
        prefs.edit()
                .putLong("baseline_mask_" + subId, mask)
                .putString("baseline_identity_" + subId, sim.identity())
                .putLong("baseline_time_" + subId, System.currentTimeMillis())
                .apply();
    }

    public void reset(int subId) {
        prefs.edit()
                .remove("baseline_mask_" + subId)
                .remove("baseline_identity_" + subId)
                .remove("baseline_time_" + subId)
                .apply();
    }

    public Validity validate(Baseline baseline, Subscriptions.Sim current) {
        if (baseline == null) {
            return Validity.NO_BASELINE;
        }
        if (current == null) {
            return Validity.SUBSCRIPTION_MISSING;
        }
        if (!baseline.identity.equals(current.identity())) {
            return Validity.SIM_REPLACED;
        }
        return Validity.OK;
    }
}
