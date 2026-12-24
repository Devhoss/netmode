package com.hossam.netmode.service;

import android.content.Context;
import android.os.Process;
import android.os.RemoteException;
import android.telephony.TelephonyManager;
import android.util.Log;

import com.hossam.netmode.INetService;

/**
 * Runs inside the Shizuku UserService process, i.e. as shell (uid 2000) on an adb-backed Shizuku.
 * <p>
 * Two paths are used, in this order:
 * <ol>
 *   <li>the platform's own phone service with an explicit subscription id (works regardless of how
 *       well a UserService Context behaves, and tolerates per-OEM AIDL shapes);</li>
 *   <li>public {@link TelephonyManager} on the UserService Context, as a fallback.</li>
 * </ol>
 * The path actually used is reported through {@link #getServiceInfo()} so a wrong or zero readback is
 * diagnosable instead of mysterious.
 */
public class NetUserService extends INetService.Stub {

    private static final String TAG = "NetModeService";

    private final Context context;
    private volatile String lastPath = "none";
    private volatile String lastError = "none";

    public NetUserService() {
        this(null);
    }

    public NetUserService(Context context) {
        this.context = context;
        Log.i(TAG, "created, context=" + (context != null) + ", uid=" + Process.myUid());
    }

    @Override
    public void destroy() {
        Log.i(TAG, "destroy");
        System.exit(0);
    }

    @Override
    public long getAllowedNetworkTypes(int subId, int reason) throws RemoteException {
        try {
            long value = ReflectiveTelephony.getAllowedNetworkTypes(subId, reason);
            lastPath = "platform-phone-service";
            return value;
        } catch (Throwable reflectiveFailure) {
            lastError = "reflective: " + reflectiveFailure;
            TelephonyManager tm = telephony(subId);
            if (tm == null) {
                throw new RemoteException("no telephony access: " + reflectiveFailure);
            }
            try {
                long value = tm.getAllowedNetworkTypesForReason(reason);
                lastPath = "telephony-manager";
                return value;
            } catch (Throwable t) {
                lastError = "telephony-manager: " + t;
                throw new RemoteException(String.valueOf(t));
            }
        }
    }

    @Override
    public boolean setAllowedNetworkTypes(int subId, int slot, int reason, long types) throws RemoteException {
        try {
            boolean ok = ReflectiveTelephony.setAllowedNetworkTypes(subId, slot, reason, types);
            lastPath = "platform-phone-service";
            return ok;
        } catch (Throwable reflectiveFailure) {
            lastError = "reflective: " + reflectiveFailure;
            TelephonyManager tm = telephony(subId);
            if (tm == null) {
                throw new RemoteException("no telephony access: " + reflectiveFailure);
            }
            try {
                tm.setAllowedNetworkTypesForReason(reason, types);
                lastPath = "telephony-manager";
                return true;
            } catch (Throwable t) {
                lastError = "telephony-manager: " + t;
                throw new RemoteException(String.valueOf(t));
            }
        }
    }

    @Override
    public String getServiceInfo() {
        return "uid=" + Process.myUid()
                + " pid=" + Process.myPid()
                + " context=" + (context != null)
                + " path=" + lastPath
                + " lastError=" + lastError;
    }

    private TelephonyManager telephony(int subId) {
        if (context == null) {
            return null;
        }
        try {
            TelephonyManager base = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            if (base == null) {
                return null;
            }
            return subId > 0 ? base.createForSubscriptionId(subId) : base;
        } catch (Throwable t) {
            lastError = "context: " + t;
            return null;
        }
    }
}
