package com.tencent.wetype.plugin.hld.fl0at;

/** Class-file template only: the test loader defines it under the DEX binary name, ...float.f. */
public final class f {
    public static final f a = new f();
    public boolean fixtureFloating;
    public boolean fixtureRejectRead;

    private f() {}

    public final boolean V() {
        if (fixtureRejectRead) throw new IllegalStateException("mode unavailable");
        return fixtureFloating;
    }
}
