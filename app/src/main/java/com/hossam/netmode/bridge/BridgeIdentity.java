package com.hossam.netmode.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Date;

/**
 * The ADB client identity of this app: an RSA key pair plus the self-signed certificate adbd expects.
 * It lives only in this app's private preferences ({@code MODE_PRIVATE}) and is never exported.
 * <p>
 * This key is a full ADB key for the phone once the user pairs — that is what the pairing dialog
 * grants — so the app never shares it and offers a one-tap way to forget it.
 */
public final class BridgeIdentity {

    private static final String TAG = "NetModeBridge";
    private static final String PREFS = "netmode_bridge_identity";
    private static final String K_PRIVATE = "private_pkcs8";
    private static final String K_CERT = "cert_der";

    private BridgeIdentity() {
    }

    public static boolean exists(Context context) {
        return prefs(context).contains(K_PRIVATE) && prefs(context).contains(K_CERT);
    }

    public static synchronized void generateIfMissing(Context context) {
        if (exists(context)) {
            return;
        }
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            X500Name subject = new X500Name("CN=NetMode");
            long now = System.currentTimeMillis();
            JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                    subject,
                    BigInteger.valueOf(now),
                    new Date(now),
                    new Date(now + 10L * 365 * 24 * 60 * 60 * 1000),
                    subject,
                    pair.getPublic());
            Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                    builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())));
            prefs(context).edit()
                    .putString(K_PRIVATE, Base64.encodeToString(pair.getPrivate().getEncoded(), Base64.NO_WRAP))
                    .putString(K_CERT, Base64.encodeToString(certificate.getEncoded(), Base64.NO_WRAP))
                    .apply();
            Log.i(TAG, "generated a new ADB client identity");
        } catch (Throwable t) {
            Log.e(TAG, "key generation failed", t);
        }
    }

    public static PrivateKey privateKey(Context context) throws Exception {
        String encoded = prefs(context).getString(K_PRIVATE, null);
        if (encoded == null) {
            throw new IllegalStateException("no client key");
        }
        byte[] der = Base64.decode(encoded, Base64.NO_WRAP);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    public static Certificate certificate(Context context) throws Exception {
        String encoded = prefs(context).getString(K_CERT, null);
        if (encoded == null) {
            throw new IllegalStateException("no client certificate");
        }
        byte[] der = Base64.decode(encoded, Base64.NO_WRAP);
        return CertificateFactory.getInstance("X.509")
                .generateCertificate(new java.io.ByteArrayInputStream(der));
    }

    public static PublicKey publicKey(Context context) {
        try {
            return ((X509Certificate) certificate(context)).getPublicKey();
        } catch (Throwable t) {
            return null;
        }
    }

    public static void forget(Context context) {
        prefs(context).edit().clear().apply();
    }

    /** Short fingerprint so the user can tell identities apart; never the key itself. */
    public static String fingerprint(Context context) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey(context).getEncoded());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "n/a";
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
