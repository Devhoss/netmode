package com.hossam.netmode.bridge;

/**
 * Version of the helper's request protocol. It is reported in INFO so the app can refuse a helper
 * process that is still running from an earlier build after an update, instead of sending a write
 * that helper cannot parse.
 */
final class BridgeProtocol {

    static final int API = 2;

    private BridgeProtocol() {
    }
}
