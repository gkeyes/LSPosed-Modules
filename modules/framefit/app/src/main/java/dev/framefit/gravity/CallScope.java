package dev.framefit.gravity;

/** A synchronous dynamic scope, not a record of the tile click or the foreground app. */
final class CallScope<T> {
    interface Call { Object run() throws Throwable; }
    private final ThreadLocal<T> current = new ThreadLocal<>();
    T get() { return current.get(); }
    private void put(T value) { if (value == null) current.remove(); else current.set(value); }
    Object within(T value, Call original) throws Throwable {
        T previous = current.get();
        if (previous == value) return original.run();
        put(value);
        try { return original.run(); }
        finally { put(previous); }
    }
}
