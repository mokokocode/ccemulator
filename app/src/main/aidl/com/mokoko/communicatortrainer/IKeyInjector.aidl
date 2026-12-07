package com.mokoko.communicatortrainer;

interface IKeyInjector {
    // Shizuku calls this transaction code to stop the service
    void destroy() = 16777114;

    oneway void injectKey(int action, int keyCode, int metaState, long downTime) = 1;
}
