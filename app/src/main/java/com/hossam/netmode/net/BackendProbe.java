package com.hossam.netmode.net;

/**
 * Outcome of testing whether switching is possible *right now*, in this order: device, SIM,
 * Shizuku, authorization, bound backend, and finally an actual privileged read. Guidance for an
 * OEM restriction is only ever produced by the last step failing.
 */
public final class BackendProbe {

    public enum Status {
        READY,
        NO_TELEPHONY,
        NO_SUBSCRIPTION,
        SHIZUKU_NOT_RUNNING,
        SHIZUKU_NOT_AUTHORIZED,
        SERVICE_NOT_BOUND,
        SHELL_MISSING_PERMISSION,
        READ_FAILED
    }

    public static final class Result {
        public final Status status;
        public final String detail;
        public final int subId;

        public Result(Status status, String detail, int subId) {
            this.status = status;
            this.detail = detail;
            this.subId = subId;
        }

        public boolean ready() {
            return status == Status.READY;
        }

        /** True only when a privileged read was actually attempted and the shell was refused. */
        public boolean oemSetupLikelyNeeded() {
            return status == Status.SHELL_MISSING_PERMISSION;
        }

        public String shortText() {
            switch (status) {
                case READY:
                    return "ready";
                case NO_TELEPHONY:
                    return "no telephony";
                case NO_SUBSCRIPTION:
                    return "no active SIM";
                case SHIZUKU_NOT_RUNNING:
                    return "Shizuku not running";
                case SHIZUKU_NOT_AUTHORIZED:
                    return "Shizuku not authorized";
                case SERVICE_NOT_BOUND:
                    return "backend binding";
                case SHELL_MISSING_PERMISSION:
                    return "shell lacks MODIFY_PHONE_STATE";
                case READ_FAILED:
                default:
                    return "preference unreadable";
            }
        }
    }
}
