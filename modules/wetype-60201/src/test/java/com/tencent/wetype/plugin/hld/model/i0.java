package com.tencent.wetype.plugin.hld.model;

/** Boolean state source for a normal S1: C3() true selects editor; false selects pending. */
public final class i0 {
    public static final i0 a = new i0();
    public int fixturePendingUnits, fixtureStateReads;
    public boolean fixtureRejectRead;

    private i0() {}

    public final boolean C3() {
        fixtureStateReads++;
        if (fixtureRejectRead) throw new IllegalStateException("delete state unavailable");
        return fixturePendingUnits == 0;
    }
}
