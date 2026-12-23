package com.hossam.netmode.net;

import com.hossam.netmode.INetService;

/**
 * What the switching engine needs from a privileged backend, in the order the user has to fix things.
 * <p>
 * Two implementations exist: {@link com.hossam.netmode.bridge.NativeBridgeBackend} (this app's own ADB
 * bridge, preferred) and {@link com.hossam.netmode.shizuku.ShizukuController} (optional fallback).
 * {@link Backends} picks between them; the engine never decides for itself.
 */
public interface NetBackend {

    /** Stable name for the UI: "native", "shizuku", or null when neither is available. */
    String name();

    /** Human-readable state, ordered by what the user has to do first. */
    String state();

    /** True when this backend could serve requests if something binds it. */
    boolean isBinderAlive();

    /** True when the app is allowed to use this backend. */
    boolean hasPermission();

    /** The privileged service, or null when it is not ready yet. */
    INetService service();

    /** uid the privileged code runs as: 2000 = adb/shell, 0 = root, -1 = unknown. */
    int shellUid();

    /** Try to bring the service up (bind / connect). Must be cheap and idempotent. */
    void bind();
}
