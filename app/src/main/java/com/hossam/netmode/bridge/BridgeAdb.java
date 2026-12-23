package com.hossam.netmode.bridge;

import android.content.Context;
import android.os.Build;

import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;

/** ADB connection manager bound to this app's private client identity. */
public final class BridgeAdb extends AbsAdbConnectionManager {

    private static BridgeAdb instance;

    private final PrivateKey privateKey;
    private final Certificate certificate;

    private BridgeAdb(Context context) throws Exception {
        BridgeIdentity.generateIfMissing(context);
        this.privateKey = BridgeIdentity.privateKey(context);
        this.certificate = BridgeIdentity.certificate(context);
        setApi(Build.VERSION.SDK_INT);
        setTimeout(15, TimeUnit.SECONDS);
        setThrowOnUnauthorised(true);
    }

    public static synchronized BridgeAdb get(Context context) throws Exception {
        if (instance == null) {
            instance = new BridgeAdb(context.getApplicationContext());
        }
        return instance;
    }

    public static synchronized void reset() {
        if (instance != null) {
            try {
                instance.close();
            } catch (Throwable ignored) {
                // closing best-effort
            }
            instance = null;
        }
    }

    @Override
    protected PrivateKey getPrivateKey() {
        return privateKey;
    }

    @Override
    protected Certificate getCertificate() {
        return certificate;
    }

    @Override
    protected String getDeviceName() {
        return "NetMode";
    }
}
