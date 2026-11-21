package local.wetype.gridfont;

import android.os.Looper;
import io.github.libxposed.api.XposedInterface.Chain;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Keeps the original horizontal candidate view in the native update and selection paths. */
final class TopCandidates {
    private static final String HOST = "com.tencent.wetype.plugin.hld.";
    // 59201 maps each DEX code unit to a distinct line. Q3 calls E0.b at 0x01cd.
    private static final int ASSOCIATION_CALL_LINE = 462;

    private enum Guard {
        LOCAL_CANDIDATES,
        CLOUD_CANDIDATES,
        CANDIDATE_VISIBILITY,
        ASSOCIATION_STATUS
    }

    private TopCandidates() {}

    static void install(Entry module, ClassLoader loader, BooleanSupplier active)
            throws ReflectiveOperationException {
        Class<?> candidate = Class.forName(HOST + "candidate.ImeCandidateView", false, loader);
        Class<?> status = Class.forName(HOST + "candidate.c0", false, loader);
        Class<?> model = Class.forName(HOST + "model.N", false, loader);
        Class<?> landscape = Class.forName(HOST + "utils.E0", false, loader);
        Class<?> resultType = Class.forName(HOST + "candidate.b0", false, loader);
        Method updateWords = candidate.getDeclaredMethod("w", ArrayList.class,
                int.class, boolean.class, boolean.class);
        Method updateCloud = candidate.getDeclaredMethod("f", ArrayList.class, resultType,
                ArrayList.class, Class.forName(HOST + "candidate.u", false, loader));
        Method updateRecommendations = candidate.getDeclaredMethod("h", List.class, resultType,
                boolean.class, Class.forName("com.tencent.wxhld.info.CloudTextRecommendPosition", false, loader));
        Method updateVisibility = candidate.getDeclaredMethod("t1", int.class, int.class,
                int.class, status);
        Method hideToolbar = candidate.getDeclaredMethod("l1", int.class, int.class);
        Method strikeVisibility = candidate.getDeclaredMethod("I0", int.class, int.class,
                status, Map.class);
        Method associateVisibility = candidate.getDeclaredMethod("J0", int.class, status, Map.class);
        Method updateKeyboardStatus = model.getDeclaredMethod("Q3", boolean.class, boolean.class);
        Method skipDataInLandscape = model.getDeclaredMethod("a2", int.class);
        Method hideCandidatesInLandscape = landscape.getDeclaredMethod("a");
        Method isSplitKeyboard = landscape.getDeclaredMethod("b", int.class);

        // These predicates are small enough to be inlined into the host's candidate methods.
        for (Method caller : new Method[]{updateWords, updateCloud, updateRecommendations,
                updateVisibility, strikeVisibility,
                associateVisibility, hideToolbar, updateKeyboardStatus}) {
            module.deoptimize(caller);
        }

        ThreadLocal<Guard> scope = new ThreadLocal<>();
        module.hook(skipDataInLandscape).intercept(chain ->
                passScopedGuard(chain, scope, Guard.LOCAL_CANDIDATES));
        module.hook(isSplitKeyboard).intercept(chain -> {
            if (scope.get() == Guard.ASSOCIATION_STATUS && isAssociationStatusCall()) {
                scope.remove();
                return activeOnUiThread(active) ? false : chain.proceed();
            }
            return passScopedGuard(chain, scope, Guard.CLOUD_CANDIDATES);
        });
        module.hook(hideCandidatesInLandscape).intercept(chain ->
                passScopedGuard(chain, scope, Guard.CANDIDATE_VISIBILITY));
        module.hook(updateWords).intercept(chain ->
                activeOnUiThread(active) ? proceedScoped(chain, scope, Guard.LOCAL_CANDIDATES)
                        : chain.proceed());
        for (Method update : new Method[]{updateCloud, updateRecommendations}) {
            module.hook(update).intercept(chain ->
                    activeOnUiThread(active) ? proceedScoped(chain, scope, Guard.CLOUD_CANDIDATES)
                            : chain.proceed());
        }
        module.hook(updateVisibility).intercept(chain -> {
            int state = (int) chain.getArgs().get(0);
            if ((state == 2 || state == 3 || state == 11) && activeOnUiThread(active)) {
                return proceedScoped(chain, scope, Guard.CANDIDATE_VISIBILITY);
            }
            return chain.proceed();
        });
        module.hook(updateKeyboardStatus).intercept(chain ->
                proceedScoped(chain, scope, activeOnUiThread(active) ? Guard.ASSOCIATION_STATUS : null));
        module.hook(hideToolbar).intercept(chain ->
                (int) chain.getArgs().get(0) == 11 && activeOnUiThread(active)
                        ? proceedScoped(chain, scope, Guard.CANDIDATE_VISIBILITY) : chain.proceed());
    }

    private static boolean isAssociationStatusCall() {
        // Inspect the nearest host caller. Q3 also invokes layout and toolbar code indirectly.
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            String owner = frame.getClassName();
            if (!owner.startsWith(HOST)) continue;
            if (owner.equals(HOST + "utils.E0") && frame.getMethodName().equals("b")) continue;
            int line = frame.getLineNumber();
            return owner.equals(HOST + "model.N") && frame.getMethodName().equals("Q3")
                    && (line == ASSOCIATION_CALL_LINE || line < 0);
        }
        return false;
    }

    private static boolean activeOnUiThread(BooleanSupplier active) {
        if (Looper.myLooper() != Looper.getMainLooper()) return false;
        try {
            return active.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Object passScopedGuard(Chain chain, ThreadLocal<Guard> scope, Guard guard)
            throws Throwable {
        if (scope.get() != guard) return chain.proceed();
        scope.remove();
        return false;
    }

    private static Object proceedScoped(Chain chain, ThreadLocal<Guard> scope, Guard guard)
            throws Throwable {
        Guard previous = scope.get();
        if (guard == null && previous == null) return chain.proceed();
        scope.set(guard);
        try {
            return chain.proceed();
        } finally {
            if (previous == null) scope.remove();
            else scope.set(previous);
        }
    }
}
