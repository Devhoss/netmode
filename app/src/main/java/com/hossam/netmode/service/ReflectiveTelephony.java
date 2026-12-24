package com.hossam.netmode.service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/**
 * Talks to the platform phone service the way the framework does. Method lookup is by name and
 * arity because the ITelephony AIDL shape differs per OEM and release: Samsung One UI 8 exposes
 * {@code setAllowedNetworkTypesForReason(int, int, long)}, AOSP Android 16 a five-argument variant
 * that also takes calling package and feature id.
 * <p>
 * Android 17 blocks the reflective call (hidden-API enforcement surfaces as
 * {@code NoSuchMethodException} even though the method exists), so the write falls back to the
 * framework's own shell entry point, {@code cmd phone set-allowed-network-types-for-users}, which is
 * the supported way for a shell-uid process to change this preference. The read path is not affected.
 */
public final class ReflectiveTelephony {

    private static final String CALLING_PACKAGE = "com.android.shell";
    private static final String CMD = "/system/bin/cmd";
    private static final long SHELL_TIMEOUT_SECONDS = 8;

    private ReflectiveTelephony() {
    }

    private static Object phoneService() throws Exception {
        Object binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class)
                .invoke(null, "phone");
        if (binder == null) {
            throw new IllegalStateException("phone service unavailable");
        }
        return Class.forName("com.android.internal.telephony.ITelephony$Stub")
                .getMethod("asInterface", Class.forName("android.os.IBinder"))
                .invoke(null, binder);
    }

    private static Object invoke(Object target, String name, Object[]... candidateArgs) throws Exception {
        Exception lastFailure = null;
        for (Object[] args : candidateArgs) {
            for (Method method : target.getClass().getMethods()) {
                if (!method.getName().equals(name) || method.getParameterTypes().length != args.length) {
                    continue;
                }
                Class<?>[] types = method.getParameterTypes();
                Object[] converted = new Object[args.length];
                boolean usable = true;
                for (int i = 0; i < types.length; i++) {
                    if (types[i] == int.class && args[i] instanceof Number) {
                        converted[i] = ((Number) args[i]).intValue();
                    } else if (types[i] == long.class && args[i] instanceof Number) {
                        converted[i] = ((Number) args[i]).longValue();
                    } else if (types[i] == String.class && args[i] instanceof String) {
                        converted[i] = args[i];
                    } else if (!types[i].isPrimitive() && args[i] == null) {
                        converted[i] = null;
                    } else {
                        usable = false;
                        break;
                    }
                }
                if (!usable) {
                    continue;
                }
                try {
                    return method.invoke(target, converted);
                } catch (Exception e) {
                    lastFailure = e;
                }
            }
        }
        throw lastFailure != null ? lastFailure : new NoSuchMethodException(name);
    }

    public static long getAllowedNetworkTypes(int subId, int reason) throws Exception {
        Object phone = phoneService();
        return ((Number) invoke(phone, "getAllowedNetworkTypesForReason",
                new Object[]{subId, reason})).longValue();
    }

    /**
     * @param slot the SIM slot (not the subscription id) the target subscription lives in; negative when
     *             unknown, which only disables the shell fallback.
     */
    public static boolean setAllowedNetworkTypes(int subId, int slot, int reason, long types)
            throws Exception {
        Object phone = phoneService();
        Exception reflectionFailure;
        try {
            invoke(phone, "setAllowedNetworkTypesForReason",
                    new Object[]{subId, reason, types},
                    new Object[]{subId, reason, types, CALLING_PACKAGE, null});
            return true;
        } catch (NoSuchMethodException e) {
            reflectionFailure = e;
        } catch (Exception e) {
            if (!(e.getCause() instanceof NoSuchMethodException)) {
                throw e;
            }
            reflectionFailure = e;
        }
        if (slot < 0) {
            throw reflectionFailure;
        }
        String output = run(CMD, "phone", "set-allowed-network-types-for-users",
                "-s", String.valueOf(slot), Long.toBinaryString(types));
        if (output.contains("completed")) {
            return true;
        }
        throw new IllegalStateException("the phone service refused the change "
                + "(reflection: " + reflectionFailure.getMessage() + "; cmd phone: " + output + ")");
    }

    private static String run(String... argv) throws Exception {
        Process process = new ProcessBuilder(argv).redirectErrorStream(true).start();
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(line.trim());
            }
        }
        if (!process.waitFor(SHELL_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroy();
            return "timed out";
        }
        String text = out.toString().trim();
        return process.exitValue() == 0 ? text : "exit " + process.exitValue() + " " + text;
    }
}
