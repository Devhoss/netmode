package com.hossam.netmode.net;

/** Outcome of one switch attempt. "Applied" means the modem read back the requested bitmask. */
public final class ApplyResult {

    public final int subId;
    public final long before;
    public final long target;
    public final long after;
    public final boolean serviceAccepted;
    public final boolean verified;
    public final boolean noop;
    public final String error;

    private ApplyResult(int subId, long before, long target, long after,
                        boolean serviceAccepted, boolean verified, boolean noop, String error) {
        this.subId = subId;
        this.before = before;
        this.target = target;
        this.after = after;
        this.serviceAccepted = serviceAccepted;
        this.verified = verified;
        this.noop = noop;
        this.error = error;
    }

    public static ApplyResult noop(int subId, long current) {
        return new ApplyResult(subId, current, current, current, true, true, true, null);
    }

    public static ApplyResult done(int subId, long before, long target, long after,
                                   boolean accepted, boolean verified) {
        return new ApplyResult(subId, before, target, after, accepted, verified, false, null);
    }

    public static ApplyResult failed(int subId, long before, long target, long after, String error) {
        return new ApplyResult(subId, before, target, after, false, false, false, error);
    }

    public String verdict() {
        if (error != null) {
            return "FAILED — " + error;
        }
        if (noop) {
            return "ALREADY IN REQUESTED MODE";
        }
        if (verified) {
            return "APPLIED & VERIFIED BY READBACK";
        }
        if (serviceAccepted) {
            return "NOT APPLIED — service accepted, modem read back " + NetModes.names(after);
        }
        return "FAILED — request rejected";
    }
}
