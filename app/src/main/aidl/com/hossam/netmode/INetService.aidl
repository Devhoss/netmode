package com.hossam.netmode;

interface INetService {

    // Reserved by Shizuku server.
    void destroy() = 16777114;

    long getAllowedNetworkTypes(int subId, int reason) = 1;

    boolean setAllowedNetworkTypes(int subId, int slot, int reason, long types) = 2;

    String getServiceInfo() = 3;
}
