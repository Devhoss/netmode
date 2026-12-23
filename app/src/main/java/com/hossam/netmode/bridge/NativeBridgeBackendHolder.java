package com.hossam.netmode.bridge;

import android.content.Context;

import com.hossam.netmode.net.Backends;

/** Tiny holder so receivers can reach the one backend instance the app already owns. */
final class NativeBridgeBackendHolder {

    private NativeBridgeBackendHolder() {
    }

    static NativeBridgeBackend get(Context context) {
        return Backends.get(context.getApplicationContext()).nativeBridge();
    }
}
