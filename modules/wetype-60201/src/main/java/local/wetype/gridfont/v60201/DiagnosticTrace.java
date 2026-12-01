package local.wetype.gridfont.v60201;

import java.util.function.Consumer;

/** Bounded per-process milestones. An opt-in logger replays early milestones once, in order. */
final class DiagnosticTrace {
    record Snapshot(long phases, int latest) { }

    private final Consumer<Scene60201.State> sink;
    private final Scene60201.State[] order = new Scene60201.State[Scene60201.State.values().length];
    private long phases, printed;
    private int count, latest = -1;
    private boolean logging;

    DiagnosticTrace(Consumer<Scene60201.State> sink, boolean logging) {
        this.sink = sink;
        this.logging = logging;
    }

    synchronized void record(Scene60201.State stage) {
        latest = stage.ordinal();
        long bit = 1L << latest;
        if ((phases & bit) == 0) {
            order[count++] = stage;
            phases |= bit;
        }
        if (logging) emit(stage);
    }

    synchronized void setLogging(boolean enabled) {
        if (logging == enabled) return;
        logging = enabled;
        if (enabled) for (int i = 0; i < count; i++) emit(order[i]);
    }

    synchronized Snapshot snapshot() { return new Snapshot(phases, latest); }

    private void emit(Scene60201.State stage) {
        long bit = 1L << stage.ordinal();
        if ((printed & bit) != 0) return;
        printed |= bit;
        try { sink.accept(stage); }
        catch (RuntimeException | LinkageError ignored) { /* logs never affect keyboard initialization */ }
    }
}
