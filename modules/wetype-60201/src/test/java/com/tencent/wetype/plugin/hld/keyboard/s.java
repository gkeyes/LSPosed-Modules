package com.tencent.wetype.plugin.hld.keyboard;

import android.content.Context;
import android.widget.FrameLayout;

/** Synthetic common keyboard type, deliberately not an exact S1. */
public class s extends FrameLayout {
    public s(Context context) { super(context); }

    /** keyboard/s$a: argument order is (target, units, status), NOT (units, target, status). */
    public static final class a {
        private final int target, units;
        private final b status;

        public a(int target, int units, b status) {
            this.target = target;
            this.units = units;
            this.status = status;
        }

        public final int a() { return units; }
        public final int b() { return target; }
        public final b c() { return status; }
    }

    /** The DEX fields a, b and c reference enum instances named First, Continue and Last. */
    public enum b {
        First, Continue, Last;
        public static final b a = First, b = Continue, c = Last;
    }
}
