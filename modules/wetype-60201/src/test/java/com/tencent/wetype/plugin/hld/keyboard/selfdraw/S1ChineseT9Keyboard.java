package com.tencent.wetype.plugin.hld.keyboard.selfdraw;

import android.content.Context;

/** Minimal ordinary keyboard; does not mount anything or emulate a hook. */
public class S1ChineseT9Keyboard extends o {
    public S1ChineseT9Keyboard(Context context) { super(context); }
    public int realignCount;
    public void c3(){realignCount++;}
}
