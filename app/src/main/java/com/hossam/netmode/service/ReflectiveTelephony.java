package com.hossam.netmode.service;

import java.lang.reflect.Method;

/**
 * Talks to the platform phone service the way the framework does. Method lookup is by name and
 * arity because the ITelephony AIDL shape differs per OEM and release: Samsung One UI 8 exposes
 * {@code setAllowedNetworkTypesForReason(int, int, long)}, AOSP Android 16 a five-argument variant
 * that also takes calling package and feature id.
 */
public final class ReflectiveTelephony {

    private static final String CALLING_PACKAGE = "com.android.shell";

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

    public static boolean setAllowedNetworkTypes(int subId, int reason, long types) throws Exception {
        Object phone = phoneService();
        invoke(phone, "setAllowedNetworkTypesForReason",
                new Object[]{subId, reason, types},
                new Object[]{subId, reason, types, CALLING_PACKAGE, null});
        return true;
    }
}
