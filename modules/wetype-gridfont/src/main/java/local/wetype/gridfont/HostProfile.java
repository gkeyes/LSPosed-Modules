package local.wetype.gridfont;

/** Reflection bindings verified against particular WeType builds, not just similar signatures. */
enum HostProfile {
    V59201(59201, "4.0.1",
            new Pad("o", "Q1", "wc.a", "wa.f", "wa.h", "p0", "l0", "B3", "w1"),
            new Candidates("c0", "b0", "w", "t1", "l1", "I0", "J0", "Q3", 462)),
    V55206(55206, "3.5.2",
            new Pad("n", "P1", "bc.a", "aa.f", "aa.h", "o0", "k0", "z3", "u1"),
            new Candidates("d0", "c0", "x", "v1", "n1", "K0", "L0", "L3", 440));

    // 59201: c.h0 attaches the panel before aligning it; S1.e3 re-aligns on a side switch.
    record LayoutLifecycle(String keyboardOwner, String shown, String sideChanged,
            String readKeyboardData, String alignBridge) {}

    LayoutLifecycle layoutLifecycle() {
        return this == V59201 ? new LayoutLifecycle("c", "h0", "e3", "P1", "f") : null;
    }

    static final String HLD = "com.tencent.wetype.plugin.hld.";
    final int versionCode;
    final String versionName;
    final Pad pad;
    final Candidates candidates;

    HostProfile(int versionCode, String versionName, Pad pad, Candidates candidates) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.pad = pad;
        this.candidates = candidates;
    }

    boolean matches(long code, String name) {
        return code == versionCode && (versionName.equals(name)
                || (versionName + "." + versionCode).equals(name));
    }

    record Pad(String drawingView, String configure, String alignCallback, String actionListener,
            String textKey, String overlayKeyboard, String currentKeyboard, String pendingEmpty,
            String findKey) {}

    record Candidates(String status, String result, String updateWords, String updateVisibility,
            String hideToolbar, String strikeVisibility, String associateVisibility,
            String updateKeyboardStatus, int associationCallLine) {
        boolean isAssociationCaller(StackTraceElement frame) {
            int line = frame.getLineNumber();
            return frame.getClassName().equals(HLD + "model.N")
                    && frame.getMethodName().equals(updateKeyboardStatus)
                    && (line == associationCallLine || line < 0);
        }
    }
}
