package com.hossam.netmode.bridge;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Finds the two Wireless debugging endpoints adbd advertises: {@code _adb-tls-pairing._tcp} (only while
 * the pairing dialog is open) and {@code _adb-tls-connect._tcp}. Discovery is a convenience — manual
 * port entry always works and needs no permission.
 */
public final class BridgePortDiscovery {

    public interface Listener {
        void onPort(String serviceType, String host, int port, boolean ours);
    }

    private final NsdManager nsd;
    private final Listener listener;
    private final List<NsdManager.DiscoveryListener> active = new ArrayList<>();

    public BridgePortDiscovery(Context context, Listener listener) {
        this.nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        this.listener = listener;
    }

    public void start() {
        browse("_adb-tls-pairing._tcp");
        browse("_adb-tls-connect._tcp");
    }

    /** The keep-ready service only cares about an already-authorized connect endpoint. */
    public void startConnectOnly() {
        browse("_adb-tls-connect._tcp");
    }

    public void stop() {
        for (NsdManager.DiscoveryListener l : active) {
            try {
                nsd.stopServiceDiscovery(l);
            } catch (Throwable ignored) {
                // already stopped
            }
        }
        active.clear();
    }

    private void browse(String type) {
        NsdManager.DiscoveryListener discovery = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo info) {
                try {
                    nsd.resolveService(info, new NsdManager.ResolveListener() {
                        @Override
                        public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                        }

                        @Override
                        public void onServiceResolved(NsdServiceInfo resolved) {
                            InetAddress host = resolved.getHost();
                            int port = resolved.getPort();
                            if (host == null || port <= 0) {
                                return;
                            }
                            listener.onPort(type, host.getHostAddress(), port, isLocal(host));
                        }
                    });
                } catch (Throwable ignored) {
                    // resolution is best-effort
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo serviceInfo) {
            }

            @Override
            public void onDiscoveryStopped(String serviceType) {
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {
            }
        };
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery);
            active.add(discovery);
        } catch (Throwable ignored) {
            // discovery is optional
        }
    }

    static boolean isLocal(InetAddress candidate) {
        for (String own : localAddresses()) {
            if (own.equals(candidate.getHostAddress())) {
                return true;
            }
        }
        return false;
    }

    public static List<String> localAddresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        out.add(address.getHostAddress());
                    }
                }
            }
        } catch (Throwable ignored) {
            // best-effort only
        }
        return out;
    }
}
