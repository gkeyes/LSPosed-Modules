package io.github.gkeyes.wxnorerecall;

/** Shared constants (also inlined into the hooked WeChat process). */
final class Const {
    static final String TAG = "WxNoRevoke";
    static final String WECHAT = "com.tencent.mm";
    static final String MODULE_PKG = "io.github.gkeyes.wxnorerecall";
    static final String AUTHORITY = "io.github.gkeyes.wxnorerecall.provider";
    static final String ACTION_STATUS = "io.github.gkeyes.wxnorerecall.STATUS";

    static final String PREFS = "wxnorerecall";
    static final String K_BLOCK_PEER = "block_peer";
    static final String K_BLOCK_SELF = "block_self";
    static final String K_TOAST = "toast";
    static final String K_REWRITE_TIP = "rewrite_tip";
    static final String K_DB_NET = "db_net";
    static final String K_LOG_EVENTS = "log_events";

    static final String[] BOOL_KEYS = {
            K_BLOCK_PEER, K_BLOCK_SELF, K_TOAST, K_REWRITE_TIP, K_DB_NET, K_LOG_EVENTS
    };

    /** Cache schema: bump when the resolver logic changes so old caches are discarded. */
    static final int CACHE_SCHEMA = 4;

    private Const() {
    }
}
