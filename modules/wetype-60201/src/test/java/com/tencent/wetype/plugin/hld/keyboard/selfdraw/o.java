package com.tencent.wetype.plugin.hld.keyboard.selfdraw;

import android.content.Context;
import com.tencent.wetype.plugin.hld.keyboard.s;

/** The production layout callback is declared here, NOT on S1. */
public class o extends s {
    public o(Context context) { super(context); }

    // Just the fixed-ID model and instance-bound listener surface (60201 DEX).
    public final java.util.Map<String, j> fixtureModels = new java.util.HashMap<>();
    public final java.util.List<String> fixtureLookups = new java.util.ArrayList<>();
    public wa.f fixtureListener;
    public boolean fixtureRejectListenerRead;
    public int fixtureListenerReads;

    public final j u1(String id, boolean copy) {
        String key = copy ? id + "_copy" : id;
        fixtureLookups.add(key);
        return fixtureModels.get(key);
    }

    public final wa.f getKeyboardActionListener() {
        fixtureListenerReads++;
        if (fixtureRejectListenerRead) throw new IllegalStateException("listener unavailable");
        return fixtureListener;
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
    }
}
