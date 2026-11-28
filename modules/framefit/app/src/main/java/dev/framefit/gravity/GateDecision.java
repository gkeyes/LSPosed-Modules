package dev.framefit.gravity;

/** Value from the *actual*, short-circuiting admission check. No policy is inferred from the trace. */
final class GateDecision {
    final String reason, pkg, detail;
    final long extent;
    private GateDecision(String reason, String pkg) { this(reason,pkg,0L,null); }
    private GateDecision(String reason,String pkg,long extent) { this(reason,pkg,extent,null); }
    private GateDecision(String reason,String pkg,long extent,String detail) {
        this.reason=reason; this.pkg=pkg; this.extent=extent; this.detail=detail;
    }
    private static GateDecision denied(String reason) { return new GateDecision(reason,null); }
    static GateDecision pass(String packageName) { return new GateDecision("PASS",packageName); }
    static final String FULL = "PASS_FULL_FRAGMENT";
    static GateDecision passFragment(String packageName,long extent) { return new GateDecision(FULL,packageName,extent); }
    static GateDecision passFragment(String packageName,long extent,String detail) {
        return new GateDecision(FULL,packageName,extent,detail);
    }
    static GateDecision fragmentRejection(String proofCode) { return denied(proofCode); }

    static final GateDecision STOCK=denied("STOCK"), NO_AR=denied("NO_AR"), NO_CTRL=denied("NO_CTRL"),
            NO_CONFIG=denied("NO_CONFIG"), CTRL_TYPE=denied("CTRL_TYPE"), OWNER=denied("OWNER"),
            ORIENTATION=denied("ORIENTATION"), PORTRAIT_PROOF=denied("PORTRAIT_PROOF"), NO_TASK=denied("NO_TASK"),
            NO_TASK_STUB=denied("NO_TASK_STUB"), RUNTIME_FULLSCREEN=denied("RUNTIME_FULLSCREEN"),
            NO_APP_INFO=denied("NO_APP_INFO"), SYSTEM_APP=denied("SYSTEM_APP"), PACKAGE=denied("PACKAGE"),
            NOT_WIDE=denied("NOT_WIDE"), MULTI_SPLIT=denied("MULTI_SPLIT"), EMBEDDED=denied("EMBEDDED"),
            GAME=denied("GAME"), FULLSCREEN_BYPASS=denied("FULLSCREEN_BYPASS"), NOT_SCENE=denied("NOT_SCENE"),
            ERROR=denied("GUARD_ERROR");
}
