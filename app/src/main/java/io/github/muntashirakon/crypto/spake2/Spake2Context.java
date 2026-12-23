// SPDX-License-Identifier: Apache-2.0
package io.github.muntashirakon.crypto.spake2;

/**
 * SPAKE2 (edwards25519) as ADB pairing uses it, backed by BoringSSL's own implementation through a
 * small JNI shim ({@code libnetmode_pairing.so}).
 * <p>
 * This class replaces the LGPL-3.0 {@code spake2-android} artifact while keeping its exact shape, so
 * libadb-android's pairing code — roles, identity strings, message framing and the AES-GCM layer on top
 * — is untouched. The transcript is produced by BoringSSL's {@code SPAKE2_*} functions, the same ones
 * AOSP's {@code pairing_auth} calls, so there is no second implementation of the protocol.
 */
public final class Spake2Context implements AutoCloseable {

    /** BoringSSL's SPAKE2 message and key sizes; both are fixed by the curve. */
    private static final int MAX_MSG = 128;
    private static final int MAX_KEY = 64;

    static {
        System.loadLibrary("netmode_pairing");
    }

    private long handle;

    public Spake2Context(Spake2Role role, byte[] myName, byte[] theirName) {
        if (role == null || myName == null || theirName == null) {
            throw new IllegalArgumentException("role and identity names are required");
        }
        handle = nativeCreate(role == Spake2Role.Alice ? 0 : 1, myName, theirName);
        if (handle == 0L) {
            throw new IllegalStateException("SPAKE2_CTX_new failed");
        }
    }

    /** Our outgoing message; BoringSSL decides its length. */
    public byte[] generateMessage(byte[] password) {
        requireLive();
        if (password == null) {
            throw new IllegalArgumentException("password is required");
        }
        byte[] message = new byte[MAX_MSG];
        int length = nativeGenerate(handle, password, message);
        if (length <= 0) {
            throw new IllegalStateException("SPAKE2_generate_msg failed");
        }
        byte[] out = new byte[length];
        System.arraycopy(message, 0, out, 0, length);
        return out;
    }

    /** Completes the exchange and returns the raw shared key, or null if the peer's message is rejected. */
    public byte[] processMessage(byte[] theirMessage) {
        requireLive();
        if (theirMessage == null) {
            throw new IllegalArgumentException("peer message is required");
        }
        byte[] key = new byte[MAX_KEY];
        int length = nativeProcess(handle, theirMessage, key);
        if (length <= 0) {
            return null;
        }
        byte[] out = new byte[length];
        System.arraycopy(key, 0, out, 0, length);
        return out;
    }

    public void destroy() {
        if (handle != 0L) {
            nativeFree(handle);
            handle = 0L;
        }
    }

    @Override
    public void close() {
        destroy();
    }

    private void requireLive() {
        if (handle == 0L) {
            throw new IllegalStateException("context destroyed");
        }
    }

    private static native long nativeCreate(int role, byte[] myName, byte[] theirName);

    private static native int nativeGenerate(long handle, byte[] password, byte[] out);

    private static native int nativeProcess(long handle, byte[] theirMessage, byte[] outKey);

    private static native void nativeFree(long handle);
}
