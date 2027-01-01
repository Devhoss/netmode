package com.hossam.netmode.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.hossam.netmode.INetService;
import com.hossam.netmode.net.NetBackend;
import com.hossam.netmode.shizuku.ShizukuController;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.muntashirakon.adb.AdbStream;

/**
 * This app's own privileged backend: pair once over Wireless debugging, then a shell-uid helper serves the
 * same three operations the Shizuku UserService does — without Shizuku, root, a second app or any
 * privileged permission.
 * <p>
 * Security posture: the ADB key never leaves app-private storage; the helper's token is minted inside the
 * helper and handed to the app once; each request is authenticated with HMAC over a per-connection nonce;
 * the app refuses any helper that does not report uid 2000; and nothing here can enable Wireless
 * Debugging on the user's behalf.
 */
public final class NativeBridgeBackend implements NetBackend {

    private static final String TAG = "NetModeBridge";
    private static final String PREFS = "netmode_bridge";
    private static final String K_HELPER_PORT = "helper_port";
    private static final String K_TOKEN = "handoff_token";
    private static final String K_CONNECT_PORT = "connect_port";
    private static final String K_PAIRED = "paired";
    private static final String K_KEEP_READY = "keep_ready";
    private static final String STALE_HELPER = "helper is from an earlier build";
    private static final long PROBE_CACHE_MS = 2000;

    private final Context context;
    private final ShizukuController shizuku;
    private final SharedPreferences prefs;
    private final AtomicBoolean busy = new AtomicBoolean();

    private volatile BridgeNetService service;
    private volatile boolean reachable;
    private volatile long lastProbeMs;
    private volatile String lastError;

    public NativeBridgeBackend(Context context, ShizukuController shizuku) {
        this.context = context;
        this.shizuku = shizuku;
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        BridgeIdentity.generateIfMissing(context);
    }

    // ---------------------------------------------------------------- NetBackend

    @Override
    public String name() {
        return "native";
    }

    @Override
    public boolean hasPermission() {
        return prefs.getBoolean(K_PAIRED, false);
    }

    /**
     * True while the user wants NetMode to keep its helper reachable. Existing paired installs default
     * to on; an explicit Stop/Forget turns it off until the next successful Connect.
     */
    public boolean keepReady() {
        return hasPermission() && prefs.getBoolean(K_KEEP_READY, true);
    }

    /** A user-driven Connect succeeded: allow the keep-ready service to recover the helper again. */
    public synchronized void enableKeepReady() {
        prefs.edit().putBoolean(K_KEEP_READY, true).apply();
    }

    @Override
    public boolean isBinderAlive() {
        return !helperPort().isEmpty();
    }

    @Override
    public INetService service() {
        refreshReachability();
        return service;
    }

    @Override
    public int shellUid() {
        refreshReachability();
        return reachable ? 2000 : -1;
    }

    @Override
    public void bind() {
        if (reachable) {
            return;
        }
        if (helperPort().isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (now - lastProbeMs < PROBE_CACHE_MS) {
            return;
        }
        lastProbeMs = now;
        if (!busy.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                refreshReachability();
            } finally {
                busy.set(false);
            }
        }, "bridge-probe").start();
    }

    @Override
    public String state() {
        if (!hasPermission()) {
            return "Native bridge: not paired";
        }
        String port = helperPort();
        if (port.isEmpty()) {
            return "Native bridge: paired, helper not running";
        }
        refreshReachability();
        if (reachable) {
            return "Native bridge: ready (uid 2000, channel " + port + ")";
        }
        if (STALE_HELPER.equals(lastError)) {
            return "Native bridge: helper is from an earlier build — reconnect";
        }
        return "Native bridge: paired, helper not answering" + (lastError != null ? " [" + lastError + "]" : "");
    }

    // ---------------------------------------------------------------- pairing

    /** Pairs with this phone's own adbd. Call off the main thread. */
    public boolean pair(int port, String code) throws Exception {
        BridgeAdb adb = BridgeAdb.get(context);
        boolean ok = adb.pair("127.0.0.1", port, code);
        prefs.edit()
                .putString("pair_port", String.valueOf(port))
                .putBoolean(K_PAIRED, ok)
                // Auto-reconnect starts only after the user-driven Connect in SetupActivity succeeds.
                .putBoolean(K_KEEP_READY, false)
                .apply();
        Log.i(TAG, "pair port=" + port + " ok=" + ok);
        return ok;
    }

    public synchronized void forget() {
        prefs.edit().putBoolean(K_KEEP_READY, false).apply();
        stopHelper();
        BridgeIdentity.forget(context);
        prefs.edit().clear().apply();
        BridgeAdb.reset();
        service = null;
        reachable = false;
        Log.i(TAG, "identity and token forgotten");
    }

    // ---------------------------------------------------------------- helper lifecycle

    /**
     * Connects over loopback, launches the helper, reads its READY line and keeps only the port and token.
     * Requires Wireless debugging to be ON (the user enables it; this app never does).
     */
    public synchronized String startHelper() throws Exception {
        String connectPort = prefs.getString(K_CONNECT_PORT, "");
        if (connectPort.isEmpty()) {
            throw new IllegalStateException("no Wireless debugging port yet — open Settings → Wireless "
                    + "debugging and note the port, or pair again");
        }
        return startHelper(Integer.parseInt(connectPort));
    }

    public synchronized String startHelper(int connectPort) throws Exception {
        return startHelperLocked(connectPort);
    }

    /**
     * The keep-ready service's entry point. It re-checks the user's consent under the same lock that
     * Stop/Forget takes, so an in-flight background reconnect can never overwrite an explicit Stop.
     */
    public synchronized String startHelperFromKeeper(int connectPort) throws Exception {
        if (!keepReady()) {
            throw new IllegalStateException("automatic reconnect is off");
        }
        return startHelperLocked(connectPort);
    }

    private String startHelperLocked(int connectPort) throws Exception {
        // Another caller (activity, keep-ready service) may have connected us already.
        lastProbeMs = 0;
        refreshReachability();
        if (reachable) {
            return helperPort() + " uid=2000";
        }
        if (STALE_HELPER.equals(lastError)) {
            stopStaleHelper();
        }
        prefs.edit().remove(K_TOKEN).remove(K_HELPER_PORT).apply();
        BridgeAdb adb = BridgeAdb.get(context);
        if (!adb.connect("127.0.0.1", connectPort)) {
            throw new IllegalStateException("adbd refused the connection — is Wireless debugging on, and "
                    + "is this phone still paired?");
        }
        try {
            int base = freeLoopbackPort();
            Exception lastFailure = null;
            for (int candidate : new int[]{base, base + 1, base + 2}) {
                try {
                    String ready = launch(adb, candidate);
                    if (ready != null) {
                        String[] parts = ready.trim().split(" ");
                        prefs.edit()
                                .putString(K_HELPER_PORT, parts[1])
                                .putString(K_TOKEN, parts[2])
                                .putString(K_CONNECT_PORT, String.valueOf(connectPort))
                                .apply();
                        service = new BridgeNetService(new BridgeHelperClient(
                                Integer.parseInt(parts[1]), parts[2]));
                        reachable = true;
                        Log.i(TAG, "helper ready on " + parts[1] + " (token redacted)");
                        return parts[1] + " uid=2000";
                    }
                } catch (Exception e) {
                    lastFailure = e;
                }
            }
            throw lastFailure != null ? lastFailure : new IllegalStateException("helper did not answer");
        } finally {
            try {
                adb.disconnect();
            } catch (Throwable ignored) {
                // best effort
            }
            BridgeAdb.reset();
        }
    }

    /** Backgrounded so it outlives the ADB session; the short-lived shell keeps stdout open for READY. */
    private String launch(BridgeAdb adb, int channelPort) throws Exception {
        String command = "CLASSPATH=" + context.getPackageCodePath()
                + " setsid app_process /system/bin " + BridgeHelperMain.class.getName() + " " + channelPort
                + " " + context.getPackageName()
                + " < /dev/null 2>/dev/null & sleep 3";
        AdbStream stream = adb.openStream("shell:" + command);
        try {
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(stream.openInputStream()));
            String line;
            long deadline = System.currentTimeMillis() + 6000;
            while (System.currentTimeMillis() < deadline && (line = reader.readLine()) != null) {
                if (line.startsWith("READY ")) {
                    return line;
                }
                Log.i(TAG, "helper: " + line);
            }
        } finally {
            stream.close();
        }
        return null;
    }

    public synchronized void stopHelper() {
        String port = helperPort();
        String token = prefs.getString(K_TOKEN, null);
        if (!port.isEmpty() && token != null) {
            try {
                new BridgeHelperClient(Integer.parseInt(port), token).stop();
            } catch (Throwable ignored) {
                // already gone
            }
        }
        prefs.edit().remove(K_HELPER_PORT).remove(K_TOKEN).apply();
        service = null;
        reachable = false;
        lastProbeMs = 0;
    }

    /** Explicit user Stop: end the helper and keep the background service from relaunching it. */
    public synchronized void stopAndDisableAuto() {
        prefs.edit().putBoolean(K_KEEP_READY, false).apply();
        stopHelper();
    }

    private void stopStaleHelper() {
        String port = helperPort();
        String token = prefs.getString(K_TOKEN, null);
        if (port.isEmpty() || token == null) {
            return;
        }
        try {
            new BridgeHelperClient(Integer.parseInt(port), token).stop();
        } catch (Throwable ignored) {
            // an old protocol may not understand STOP; clearing its token still disarms it
        }
    }

    public void setConnectPort(String port) {
        prefs.edit().putString(K_CONNECT_PORT, port.trim()).apply();
    }

    public String connectPort() {
        return prefs.getString(K_CONNECT_PORT, "");
    }

    public String helperPort() {
        return prefs.getString(K_HELPER_PORT, "");
    }

    // ---------------------------------------------------------------- internals

    /** Cheap, cached reachability check; also refreshes the proxy when the helper came back. */
    private void refreshReachability() {
        String port = helperPort();
        String token = prefs.getString(K_TOKEN, null);
        if (port.isEmpty() || token == null) {
            service = null;
            reachable = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastProbeMs < PROBE_CACHE_MS) {
            return;
        }
        lastProbeMs = now;
        try {
            BridgeHelperClient client = new BridgeHelperClient(Integer.parseInt(port), token);
            String info = client.info();
            if (!info.contains("api=" + BridgeProtocol.API)) {
                service = null;
                reachable = false;
                lastError = STALE_HELPER;
                return;
            }
            service = new BridgeNetService(client);
            reachable = true;
            lastError = null;
        } catch (Exception e) {
            service = null;
            reachable = false;
            lastError = e.getClass().getSimpleName();
        }
    }

    private int freeLoopbackPort() throws Exception {
        try (java.net.ServerSocket probe = new java.net.ServerSocket(0, 1,
                InetAddress.getByName("127.0.0.1"))) {
            return probe.getLocalPort();
        }
    }

    /** Only used by diagnostics: confirms the helper answers on loopback before reporting ready. */
    static boolean portAnswers(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 400);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
