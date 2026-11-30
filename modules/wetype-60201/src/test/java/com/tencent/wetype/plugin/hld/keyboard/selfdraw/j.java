package com.tencent.wetype.plugin.hld.keyboard.selfdraw;

import android.graphics.Rect;

/** Keys own distinct cap/touch bounds. All returned Rects are host-owned mutable objects. */
public final class j {
    private final o owner;
    private final Rect cap, hit;

    public j(o owner, Rect cap) {
        this.owner = owner;
        this.cap = cap;
        this.hit = new Rect(cap);
        this.hit.inset(-3, -3);
    }

    public final o W() { return owner; }
    public final Rect t() { return cap; }
    public final Rect F() { return hit; }
}
