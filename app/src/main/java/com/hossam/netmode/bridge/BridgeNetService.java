package com.hossam.netmode.bridge;

import android.os.RemoteException;

import com.hossam.netmode.INetService;

/**
 * Presents the helper's three operations as the same {@link INetService} the Shizuku backend exposes, so
 * {@link com.hossam.netmode.net.NetworkModeManager} and the tile never learn which backend is in use.
 * <p>
 * It is a local stub (not a remote binder): each call is one request on the token-guarded loopback
 * channel, and nothing here can widen the op set the helper offers.
 */
public final class BridgeNetService extends INetService.Stub {

    private final BridgeHelperClient client;

    public BridgeNetService(BridgeHelperClient client) {
        this.client = client;
    }

    @Override
    public long getAllowedNetworkTypes(int subId, int reason) throws RemoteException {
        try {
            return client.read(subId);
        } catch (SecurityException e) {
            throw new SecurityException(String.valueOf(e.getMessage()));
        } catch (Exception e) {
            throw new RemoteException(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @Override
    public boolean setAllowedNetworkTypes(int subId, int slot, int reason, long types) throws RemoteException {
        try {
            return client.write(subId, slot, types);
        } catch (SecurityException e) {
            throw new SecurityException(String.valueOf(e.getMessage()));
        } catch (Exception e) {
            throw new RemoteException(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @Override
    public String getServiceInfo() {
        try {
            return client.info();
        } catch (Exception e) {
            return "helper unreachable: " + e.getMessage();
        }
    }

    @Override
    public void destroy() {
        try {
            client.stop();
        } catch (Exception ignored) {
            // the helper may already be gone
        }
    }
}
