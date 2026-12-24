package com.hossam.netmode.net;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;

import com.hossam.netmode.INetService;
import com.hossam.netmode.store.BaselineStore;
import com.hossam.netmode.telephony.Subscriptions;

import java.util.List;

/**
 * Phase 2 engine: one place that reads live state, toggles based on that state, and restores from a
 * SIM-bound baseline.
 * <p>
 * Invariants:
 * <ul>
 *   <li>every decision starts from a fresh read - no cached mask is ever the basis of a write;</li>
 *   <li>a target of 0 is never written: if the read is unusable we refuse instead of guessing;</li>
 *   <li>every write is followed by a readback within a bounded window;</li>
 *   <li>only the selected subscription is touched.</li>
 * </ul>
 */
public final class NetworkModeManager {

    private static final long VERIFY_TIMEOUT_MS = 7000;
    private static final long VERIFY_INTERVAL_MS = 300;
    private static final String PREF_TARGET_SUB = "target_sub";

    private final NetBackend backend;
    private final Subscriptions subscriptions;
    private final BaselineStore baselines;
    private final SharedPreferences prefs;

    public NetworkModeManager(Context context, NetBackend backend) {
        Context app = context.getApplicationContext();
        this.backend = backend;
        this.subscriptions = new Subscriptions(app);
        this.baselines = new BaselineStore(app);
        this.prefs = app.getSharedPreferences("netmode", Context.MODE_PRIVATE);
    }

    public Subscriptions subscriptions() {
        return subscriptions;
    }

    public BaselineStore baselines() {
        return baselines;
    }

    /** Selected subscription, falling back to the default data SIM when it is gone. */
    public int targetSubId() {
        int stored = prefs.getInt(PREF_TARGET_SUB, -1);
        List<Subscriptions.Sim> sims = subscriptions.list();
        for (Subscriptions.Sim sim : sims) {
            if (sim.subId == stored) {
                return stored;
            }
        }
        int dataSub = subscriptions.defaultDataSubId();
        for (Subscriptions.Sim sim : sims) {
            if (sim.subId == dataSub) {
                return dataSub;
            }
        }
        return sims.isEmpty() ? -1 : sims.get(0).subId;
    }

    public void setTargetSubId(int subId) {
        prefs.edit().putInt(PREF_TARGET_SUB, subId).apply();
    }

    public BackendProbe.Result probe(int subId) {
        if (!subscriptions.hasTelephony()) {
            return new BackendProbe.Result(BackendProbe.Status.NO_TELEPHONY, "no telephony service", subId);
        }
        if (subscriptions.list().isEmpty()) {
            return new BackendProbe.Result(BackendProbe.Status.NO_SUBSCRIPTION,
                    "no active subscription (SIM missing, or READ_PHONE_STATE denied)", subId);
        }
        if (subId <= 0) {
            return new BackendProbe.Result(BackendProbe.Status.NO_SUBSCRIPTION, "no target subscription", subId);
        }
        if (!backend.isBinderAlive()) {
            return new BackendProbe.Result(BackendProbe.Status.SHIZUKU_NOT_RUNNING,
                    "no privileged backend is serving yet (pair the bridge, or start Shizuku)", subId);
        }
        if (!backend.hasPermission()) {
            return new BackendProbe.Result(BackendProbe.Status.SHIZUKU_NOT_AUTHORIZED,
                    "the backend is present but this app is not authorized", subId);
        }
        if (backend.service() == null) {
            backend.bind();
            return new BackendProbe.Result(BackendProbe.Status.SERVICE_NOT_BOUND,
                    "telephony backend is binding", subId);
        }
        try {
            long mask = readAllowed(subId);
            if (mask <= 0) {
                return new BackendProbe.Result(BackendProbe.Status.READ_FAILED,
                        "framework returned an empty bitmask (0)", subId);
            }
            return new BackendProbe.Result(BackendProbe.Status.READY,
                    "shell uid " + backend.shellUid() + ", preference readable", subId);
        } catch (SecurityException e) {
            return new BackendProbe.Result(BackendProbe.Status.SHELL_MISSING_PERMISSION,
                    "SecurityException on a privileged read", subId);
        } catch (Exception e) {
            return new BackendProbe.Result(BackendProbe.Status.READ_FAILED,
                    e.getClass().getSimpleName() + ": " + e.getMessage(), subId);
        }
    }

    /** Live allowed-network-types mask. Throws rather than returning a meaningless 0. */
    public long readAllowed(int subId) throws Exception {
        INetService service = backend.service();
        if (service == null) {
            throw new IllegalStateException("backend not bound");
        }
        long mask = service.getAllowedNetworkTypes(subId, NetModes.REASON_USER);
        if (mask <= 0) {
            throw new IllegalStateException("framework returned 0 for sub " + subId);
        }
        return mask;
    }

    public ApplyResult toggle(int subId, boolean wantNr) throws Exception {
        Subscriptions.Sim sim = requireSim(subId);
        long before = readAllowed(subId);
        baselines.captureIfNeeded(subId, sim, before);
        long target = NetModes.toggle(before, wantNr);
        if (target == before) {
            return ApplyResult.noop(subId, before);
        }
        return writeAndVerify(subId, before, target);
    }

    public ApplyResult restore(int subId) throws Exception {
        BaselineStore.Baseline baseline = baselines.get(subId);
        Subscriptions.Sim sim = subscriptions.byId(subId);
        switch (baselines.validate(baseline, sim)) {
            case NO_BASELINE:
                throw new IllegalStateException("no baseline captured for this SIM yet");
            case SUBSCRIPTION_MISSING:
                throw new IllegalStateException("that subscription no longer exists");
            case SIM_REPLACED:
                throw new IllegalStateException("baseline belongs to a different SIM in that slot; "
                        + "use Re-capture baseline");
            case OK:
            default:
                break;
        }
        long before = readAllowed(subId);
        if (before == baseline.mask) {
            return ApplyResult.noop(subId, before);
        }
        return writeAndVerify(subId, before, baseline.mask);
    }

    public void recaptureBaseline(int subId) throws Exception {
        Subscriptions.Sim sim = requireSim(subId);
        long current = readAllowed(subId);
        baselines.save(subId, sim, current);
    }

    public void resetBaseline(int subId) {
        baselines.reset(subId);
    }

    private ApplyResult writeAndVerify(int subId, long before, long target) throws Exception {
        INetService service = backend.service();
        if (service == null) {
            return ApplyResult.failed(subId, before, target, before,
                    "backend not bound — " + backend.state());
        }
        Subscriptions.Sim sim = subscriptions.byId(subId);
        boolean accepted;
        try {
            accepted = service.setAllowedNetworkTypes(subId, sim == null ? -1 : sim.slot,
                    NetModes.REASON_USER, target);
        } catch (SecurityException e) {
            return ApplyResult.failed(subId, before, target, before,
                    "shell lacks MODIFY_PHONE_STATE on this build");
        } catch (Exception e) {
            return ApplyResult.failed(subId, before, target, before,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        long after = before;
        long deadline = System.currentTimeMillis() + VERIFY_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(VERIFY_INTERVAL_MS);
            after = readAllowed(subId);
            if (after == target) {
                return ApplyResult.done(subId, before, target, after, accepted, true);
            }
        }
        return ApplyResult.done(subId, before, target, after, accepted, false);
    }

    private Subscriptions.Sim requireSim(int subId) {
        Subscriptions.Sim sim = subscriptions.byId(subId);
        if (sim == null) {
            throw new IllegalStateException("subscription " + subId + " is not active right now");
        }
        return sim;
    }
}
