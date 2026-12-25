package com.dumese.qi.core.proxy;

interface IProxyService {
    String startOrReload(String configJson, int port, String workingDir);
    void stop();
    boolean isRunning();
    int getActivePort();
    String getLastError();
}
