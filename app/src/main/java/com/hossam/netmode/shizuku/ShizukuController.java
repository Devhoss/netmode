package com.hossam.netmode.shizuku;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;

import com.hossam.netmode.BuildConfig;
import com.hossam.netmode.INetService;
import com.hossam.netmode.net.NetBackend;
import com.hossam.netmode.service.NetUserService;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import rikka.shizuku.Shizuku;

/**
 * Owns the Shizuku binder and the UserService that runs our telephony calls as shell (uid 2000).
 * A UserService is used instead of a raw binder wrapper on purpose: our code then executes with the
 * device's own framework classes, so per-OEM AIDL differences cannot mismatch a transaction code.
 */
public final class ShizukuController implements NetBackend {

    public interface Listener {
        void onShizukuStateChanged();
    }

    private static final ShizukuController INSTANCE = new ShizukuController();

    public static ShizukuController get() {
        return INSTANCE;
    }

    private final Set<Listener> listeners = ConcurrentHashMap.newKeySet();
    private volatile INetService service;
    private volatile String lastError;
    private volatile boolean initialized;
    private volatile boolean binding;
    private Context appContext;

    private final Shizuku.OnBinderReceivedListener binderReceived = () -> bind();
    private final Shizuku.OnBinderDeadListener binderDead = () -> {
        service = null;
        binding = false;
        notifyListeners();
    };
    private final Shizuku.OnRequestPermissionResultListener permissionResult = (requestCode, grantResult) -> {
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bind();
        } else {
            lastError = "Shizuku permission denied";
            notifyListeners();
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = INetService.Stub.asInterface(binder);
            lastError = null;
            binding = false;
            notifyListeners();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            binding = false;
            notifyListeners();
        }
    };

    private ShizukuController() {
    }

    public void init(Context context) {
        appContext = context.getApplicationContext();
        if (initialized) {
            return;
        }
        initialized = true;
        Shizuku.addBinderReceivedListenerSticky(binderReceived);
        Shizuku.addBinderDeadListener(binderDead);
        Shizuku.addRequestPermissionResultListener(permissionResult);
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        for (Listener listener : listeners) {
            listener.onShizukuStateChanged();
        }
    }

    @Override
    public String name() {
        return "shizuku";
    }

    @Override
    public boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean hasPermission() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public int shellUid() {
        try {
            return Shizuku.getUid();
        } catch (Throwable t) {
            return -1;
        }
    }

    public void requestPermission() {
        try {
            Shizuku.requestPermission(1);
        } catch (Throwable t) {
            lastError = "requestPermission: " + t;
            notifyListeners();
        }
    }

    @Override
    public INetService service() {
        return service;
    }

    public String lastError() {
        return lastError;
    }

    @Override
    public void bind() {
        if (appContext == null || binding || service != null) {
            return;
        }
        if (!isBinderAlive() || !hasPermission()) {
            notifyListeners();
            return;
        }
        binding = true;
        try {
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                    new ComponentName(appContext.getPackageName(), NetUserService.class.getName()))
                    .daemon(false)
                    .processNameSuffix("telephony")
                    .debuggable(BuildConfig.DEBUG)
                    .version(BuildConfig.VERSION_CODE);
            Shizuku.bindUserService(args, connection);
        } catch (Throwable t) {
            binding = false;
            lastError = "bindUserService: " + t;
            notifyListeners();
        }
    }

    /** Human-readable backend state, ordered by what the user has to fix first. */
    public String state() {
        if (!isBinderAlive()) {
            return "Shizuku: not running";
        }
        if (!hasPermission()) {
            return "Shizuku: running (uid " + shellUid() + "), app not authorized";
        }
        if (service == null) {
            return "Shizuku: running (uid " + shellUid() + "), backend not bound yet"
                    + (lastError != null ? " [" + lastError + "]" : "");
        }
        return "Shizuku: ready (uid " + shellUid() + ")";
    }
}
