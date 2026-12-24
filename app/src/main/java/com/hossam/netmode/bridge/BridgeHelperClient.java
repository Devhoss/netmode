package com.hossam.netmode.bridge;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Client for the helper's restricted channel: a loopback TCP socket guarded by the helper's token,
 * speaking only READ, WRITE, INFO, PING and STOP.
 * <p>
 * It exists because a uid-2000 {@code app_process} cannot obtain a Context on Android 16 (measured:
 * {@code CONTEXT=none}) and cannot register a platform service, so a binder hand-off to the app is
 * impossible without a second app — which is the thing this project removes.
 */
public final class BridgeHelperClient {

    private static final String HOST = "127.0.0.1";

    private final int port;
    private final String token;

    public BridgeHelperClient(int port, String token) {
        this.port = port;
        this.token = token;
    }

    public long read(int subId) throws Exception {
        return Long.parseLong(call("READ " + subId));
    }

    public boolean write(int subId, int slot, long mask) throws Exception {
        try {
            return "1".equals(call("WRITE " + subId + " " + mask + " " + slot));
        } catch (IllegalStateException e) {
            if (String.valueOf(e.getMessage()).startsWith("usage WRITE")) {
                throw new IllegalStateException(
                        "the helper is from an earlier NetMode build — reconnect the bridge");
            }
            throw e;
        }
    }

    public String info() throws Exception {
        return call("INFO");
    }

    public void stop() throws Exception {
        call("STOP");
    }

    private String call(String command) throws Exception {
        try (Socket socket = new Socket(InetAddress.getByName(HOST), port)) {
            socket.setSoTimeout(5000);
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            String greeting = reader.readLine();
            if (greeting == null || !greeting.startsWith("NONCE ")) {
                throw new IllegalStateException("not the NetMode helper");
            }
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
            out.println("CMD " + mac(greeting.substring(6)) + " " + command);
            String line = reader.readLine();
            if (line == null) {
                throw new IllegalStateException("helper closed the channel");
            }
            if (line.startsWith("ERR SECURITY ")) {
                throw new SecurityException(line.substring("ERR SECURITY ".length()));
            }
            if (line.startsWith("ERR ")) {
                throw new IllegalStateException(line.substring(4));
            }
            return line.startsWith("OK ") ? line.substring(3) : line;
        }
    }

    private String mac(String nonce) throws Exception {
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(token.getBytes("US-ASCII"), "HmacSHA256"));
        byte[] out = hmac.doFinal(nonce.getBytes("US-ASCII"));
        StringBuilder sb = new StringBuilder();
        for (byte b : out) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
