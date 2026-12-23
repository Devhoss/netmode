package com.hossam.netmode.net;

import android.content.Context;

import com.hossam.netmode.bridge.NativeBridgeBackend;
import com.hossam.netmode.shizuku.ShizukuController;

/**
 * Backend priority, in one place:
 * <ol>
 *   <li>NativeBridge — this app's own ADB bridge, when it is paired and its helper answers;</li>
 *   <li>Shizuku — when it is running and this app is authorized;</li>
 *   <li>nothing — and the UI says so honestly instead of pretending.</li>
 * </ol>
 * The choice is re-evaluated on every call so a backend that comes up or dies is picked up without
 * restarting anything.
 */
public final class Backends implements NetBackend {

    private static Backends instance;

    private final NativeBridgeBackend nativeBridge;
    private final ShizukuController shizuku;

    private Backends(Context context) {
        this.nativeBridge = new NativeBridgeBackend(context.getApplicationContext(), ShizukuController.get());
        this.shizuku = ShizukuController.get();
    }

    public static synchronized Backends get(Context context) {
        if (instance == null) {
            instance = new Backends(context);
        }
        return instance;
    }

    public NativeBridgeBackend nativeBridge() {
        return nativeBridge;
    }

    public ShizukuController shizuku() {
        return shizuku;
    }

    /** The backend that would serve a request right now, or null. */
    public NetBackend active() {
        if (nativeBridge.service() != null) {
            return nativeBridge;
        }
        if (shizuku.isBinderAlive() && shizuku.hasPermission() && shizuku.service() != null) {
            return shizuku;
        }
        return null;
    }

    /** Bind/connect whichever backend is allowed to come up. Safe to call often. */
    public void bindAll() {
        nativeBridge.bind();
        shizuku.bind();
    }

    @Override
    public String name() {
        NetBackend active = active();
        return active == null ? null : active.name();
    }

    @Override
    public String state() {
        NetBackend active = active();
        if (active != null) {
            return active.state();
        }
        // Nothing is serving yet: report whichever backend is closest to working.
        if (nativeBridge.isBinderAlive() || nativeBridge.hasPermission()) {
            return nativeBridge.state() + "  ·  " + shizuku.state();
        }
        return nativeBridge.state() + "  ·  " + shizuku.state();
    }

    @Override
    public boolean isBinderAlive() {
        return nativeBridge.isBinderAlive() || shizuku.isBinderAlive();
    }

    @Override
    public boolean hasPermission() {
        return nativeBridge.hasPermission() || shizuku.hasPermission();
    }

    @Override
    public com.hossam.netmode.INetService service() {
        NetBackend active = active();
        return active == null ? null : active.service();
    }

    @Override
    public int shellUid() {
        NetBackend active = active();
        return active == null ? -1 : active.shellUid();
    }

    @Override
    public void bind() {
        bindAll();
    }
}
