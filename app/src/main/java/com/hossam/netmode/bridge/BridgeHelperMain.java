package com.hossam.netmode.bridge;

import com.hossam.netmode.service.ReflectiveTelephony;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The privileged half of the bridge, started by the app over adb as
 * {@code CLASSPATH=<apk> setsid app_process /system/bin …BridgeHelperMain <port> &}.
 * <p>
 * Runs as shell (uid 2000). It binds a loopback-only socket, mints its own 128-bit token and prints
 * {@code READY <port> <token>} once on stdout, so the secret exists only in this process and the app's
 * private preferences — never in an argument list, a log line or a file. Every later connection starts
 * with a fresh {@code NONCE} and must answer with {@code HMAC-SHA256(token, nonce)}.
 * <p>
 * The op set is deliberately tiny and fixed: READ, WRITE, INFO, PING, STOP. There is no way to ask this
 * process to run a command, read a file or touch a package.
 */
public final class BridgeHelperMain {

    private static final String LOOPBACK = "127.0.0.1";
    private static final long IDLE_TIMEOUT_MS = 30L * 60 * 1000;
    private static final long TICK_MS = 60_000;

    private static volatile long lastRequestMs = System.currentTimeMillis();
    private static volatile String lastError = "none";

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("HELPER_ERROR args");
            return;
        }
        int port = Integer.parseInt(args[0]);
        String token = randomHex();
        System.out.println("HELPER_UID=" + android.os.Process.myUid());
        System.out.flush();
        try {
            ServerSocket server = new ServerSocket(port, 4, InetAddress.getByName(LOOPBACK));
            startIdleWatchdog();
            System.out.println("READY " + server.getLocalPort() + " " + token);
            System.out.flush();
            detachStdio();
            serve(server, token);
        } catch (Throwable t) {
            System.out.println("HELPER_ERROR " + t);
            System.out.flush();
        }
    }

    /**
     * Drops the pipe back to the adb shell once the handshake is done, so the helper no longer depends
     * on the session that started it (a dying adbd closes that pipe).
     */
    private static void detachStdio() {
        try {
            java.io.PrintStream sink = new java.io.PrintStream(new java.io.FileOutputStream("/dev/null"));
            System.setOut(sink);
            System.setErr(sink);
            new java.io.FileOutputStream(java.io.FileDescriptor.out).close();
            new java.io.FileOutputStream(java.io.FileDescriptor.err).close();
        } catch (Throwable ignored) {
            // the helper still serves requests with its original stream
        }
    }

    private static void startIdleWatchdog() {
        Thread watchdog = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(TICK_MS);
                } catch (InterruptedException e) {
                    return;
                }
                if (System.currentTimeMillis() - lastRequestMs > IDLE_TIMEOUT_MS) {
                    System.out.println("HELPER_EXIT idle-timeout");
                    System.out.flush();
                    System.exit(0);
                }
            }
        }, "bridge-idle-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void serve(ServerSocket server, String token) {
        while (true) {
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(5000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                PrintWriter writer = new PrintWriter(socket.getOutputStream(), true);
                String nonce = randomHex();
                writer.println("NONCE " + nonce);
                String line = reader.readLine();
                String reply = handle(token, nonce, line);
                if ("__STOP__".equals(reply)) {
                    writer.println("OK stopping");
                    System.exit(0);
                }
                writer.println(reply);
            } catch (Throwable ignored) {
                // one bad client must not kill the helper
            }
        }
    }

    private static String handle(String token, String nonce, String line) {
        if (line == null || line.length() > 512) {
            return "ERR bad request";
        }
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 3 || !"CMD".equals(parts[0]) || !constantTimeEquals(mac(token, nonce), parts[1])) {
            return "ERR unauthorized";
        }
        // Only an authenticated request counts as activity: an unauthenticated connection must not be able
        // to keep this process alive.
        lastRequestMs = System.currentTimeMillis();
        String op = parts[2];
        try {
            switch (op) {
                case "READ": {
                    if (parts.length != 4) {
                        return "ERR usage READ <subId>";
                    }
                    int subId = parseSubId(parts[3]);
                    long mask = ReflectiveTelephony.getAllowedNetworkTypes(subId, reason(parts.length));
                    if (mask <= 0) {
                        return "ERR empty mask";
                    }
                    return "OK " + mask;
                }
                case "WRITE": {
                    if (parts.length != 5 && parts.length != 6) {
                        return "ERR usage WRITE <subId> <mask> [<slot>]";
                    }
                    int subId = parseSubId(parts[3]);
                    long mask = parseMask(parts[4]);
                    int slot = parts.length == 6 ? parseSlot(parts[5]) : -1;
                    boolean ok = ReflectiveTelephony.setAllowedNetworkTypes(subId, slot, 0, mask);
                    return "OK " + (ok ? 1 : 0);
                }
                case "INFO":
                    return "OK uid=" + android.os.Process.myUid()
                            + " pid=" + android.os.Process.myPid()
                            + " api=" + BridgeProtocol.API
                            + " path=platform-phone-service"
                            + " lastError=" + lastError;
                case "PING":
                    return "OK pong";
                case "STOP":
                    return "__STOP__";
                default:
                    return "ERR unknown op";
            }
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            if (t instanceof SecurityException) {
                return "ERR SECURITY " + t.getMessage();
            }
            return "ERR " + t;
        }
    }

    private static int reason(int ignored) {
        return 0; // ITelephony.ALLOWED_NETWORK_TYPES_REASON_USER
    }

    private static int parseSubId(String raw) {
        int subId;
        try {
            subId = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("subId is not a number");
        }
        // A real subscription id is small; anything else is a caller mistake or an attempt to make the
        // framework fall back to some other subscription.
        if (subId <= 0 || subId > 4096) {
            throw new IllegalArgumentException("invalid subId " + subId);
        }
        return subId;
    }

    private static int parseSlot(String raw) {
        int slot;
        try {
            slot = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("slot is not a number");
        }
        if (slot < 0 || slot > 3) {
            throw new IllegalArgumentException("invalid slot " + slot);
        }
        return slot;
    }

    private static long parseMask(String raw) {
        long mask;
        try {
            mask = Long.parseLong(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("mask is not a number");
        }
        if (mask <= 0 || (mask & ~0xFFFFFFFFL) != 0) {
            throw new IllegalArgumentException("invalid mask 0x" + Long.toHexString(mask));
        }
        return mask;
    }

    private static String randomHex() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return hex(bytes);
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static String mac(String token, String nonce) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(token.getBytes("US-ASCII"), "HmacSHA256"));
            return hex(hmac.doFinal(nonce.getBytes("US-ASCII")));
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }

    /** Kept so an accidental call cannot silently succeed with a digest we did not intend. */
    static String sha256Hex(String value) throws Exception {
        return hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes("US-ASCII")));
    }
}
