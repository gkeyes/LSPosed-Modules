package local.wetype.gridfont.v60201;

/** Shared fixed-field protocol. There is deliberately no text, editor or view-tree payload. */
final class DiagnosticWire {
    static final String REQUEST = "local.wetype.gridfont.v60201.DIAGNOSTIC_REQUEST";
    static final String RESULT = "local.wetype.gridfont.v60201.DIAGNOSTIC_RESULT";
    static final String NONCE = "nonce", UNTIL = "until", LOGS = "logs", REPLY = "reply";
    static final String PHASES = "phases", LATEST = "latest", PID = "pid";
    static final long WINDOW_MS = 20_000;
    private static final int COUNT = Scene60201.State.values().length;
    private static final long ALL_PHASES = -1L >>> (Long.SIZE - COUNT);

    private DiagnosticWire() { }

    static String permission(String appId) { return appId + ".permission.DIAGNOSTICS"; }

    static boolean validNonce(String nonce) {
        if (nonce == null || nonce.length() != 32) return false;
        for (int i = 0; i < nonce.length(); i++) {
            char c = nonce.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) return false;
        }
        return true;
    }

    static boolean validDeadline(long now, long until) {
        return now >= 0 && until > now && until - now <= WINDOW_MS;
    }

    static boolean validPhases(long bits, int latest) {
        if (bits == 0) return latest == -1;
        return (bits & ~ALL_PHASES) == 0 && latest >= 0 && latest < COUNT
                && (bits & (1L << latest)) != 0;
    }
}
