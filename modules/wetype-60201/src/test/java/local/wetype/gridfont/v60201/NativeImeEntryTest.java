package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import com.tencent.wetype.plugin.hld.WxHldService;
import com.tencent.wetype.plugin.hld.alternativet9.ImeAlternativeWordsPanel;
import com.tencent.wetype.plugin.hld.candidate.ImeCandidateView;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.model.N;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/** Exercises the real module, scene, and native lease; only the host S4 probe is substituted. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w720dp-h960dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeImeEntryTest {
    private static final String APP = "com.tencent.wetype";
    private static final String ARCHIVE = "/synthetic/60201/base.apk";
    private static final String WRONG_ARCHIVE = "/synthetic/replaced/base.apk";
    private static final int WIDTH = 560, HEIGHT = 240, HEADER = 48, RETRY_BUDGET_MS = 750;

    private final Hooks hooks = new Hooks();
    private final List<String> checkedArchives = new ArrayList<>();
    private final List<ClassLoader> hostRequests = new ArrayList<>(), nativeRequests = new ArrayList<>();
    private final ClassLoader loader = WxHldService.class.getClassLoader();
    private ActivityController<Activity> controller;
    private WxHldService service;
    private FrameLayout root, area, slot;
    private S1ChineseT9Keyboard keyboard;
    private ImeCandidateView top;
    private View panel;
    private Rect initialKeyboard, initialPanel;
    private Object windowToken;

    @Before public void attachWideHost() throws Throwable {
        controller = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = controller.get();
        FrameLayout stage = new FrameLayout(activity);
        activity.setContentView(stage);
        controller.windowFocusChanged(true);
        service = Robolectric.buildService(WxHldService.class).get();

        root = new FrameLayout(activity); // Not an ImeRootView: only service create can discover it.
        top = new ImeCandidateView(activity);
        top.setId(0x7f0900e7);
        Method candidateGate = N.class.getDeclaredMethod("a2", int.class);
        top.gate = type -> (Boolean) hooks.call(candidateGate, N.a, type);
        area = new FrameLayout(activity);
        area.setId(0x7f0902a4);
        keyboard = new S1ChineseT9Keyboard(activity);
        slot = new FrameLayout(activity);
        slot.setId(0x7f0903c3);
        slot.setPadding(7, 8, 9, 4); // Force window placement to account for both slot origin and padding.
        panel = new ImeAlternativeWordsPanel(activity);
        stage.addView(root, frame(WIDTH, HEADER + HEIGHT, 31, 37));
        root.addView(top, frame(WIDTH, HEADER, 0, 0));
        root.addView(area, frame(WIDTH, HEIGHT, 0, HEADER));
        area.addView(keyboard, frame(WIDTH, HEIGHT, 0, 0));
        keyboard.addView(slot, frame(530, 236, 17, 2));
        slot.addView(panel, frame(220, 216, 277, 4));
        N.a.selected = keyboard;
        N.a.top = top;
        advanceFrames(30);
        assertTrue(panel.isAttachedToWindow());
        initialKeyboard = windowBounds(keyboard);
        initialPanel = windowBounds(panel);
        windowToken = keyboard.getWindowToken();
        assertNotNull(windowToken);
        assertEquals(WIDTH, initialKeyboard.width());
        assertEquals(220, initialPanel.width());
    }

    @After public void closeWindow() {
        try { if (controller != null) controller.close(); }
        finally { N.a.selected = null; N.a.top = null; }
    }

    @Test public void serviceEntryRetriesSameGeometryAndPublishesOnlyTheNativeClip() throws Throwable {
        NativeFixture access = new NativeFixture();
        List<Integer> stockVisibilityOnAdd = new ArrayList<>();
        slot.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) {
                assertTrue(child instanceof NativeNumberClip);
                stockVisibilityOnAdd.add(panel.getVisibility());
            }
            @Override public void onChildViewRemoved(View parent, View child) {}
        });
        load(ARCHIVE, access);
        assertTrue(hooks.registered(createMethod()));
        assertEquals(List.of(ARCHIVE), checkedArchives);
        assertEquals(List.of(loader), hostRequests);
        assertEquals(List.of(loader), nativeRequests);
        assertEquals(List.of("MODULE_LOADED", "PACKAGE_READY"), hooks.phases.subList(0, 2));
        assertTrue(hooks.phases.contains("REGISTERED"));
        assertFalse(hooks.phases.contains("MOUNTED"));
        traversal(); // Module is installed, but no host entry event has fired.
        assertTrue(access.attempts.isEmpty());
        assertStockOnly();
        assertCandidateRoute(false);

        createInputView();
        traversal(); // The first probe explicitly reports a transient failure.
        assertEquals(1, access.attempts.size());
        assertStockOnly();
        assertCandidateRoute(false);

        // No host lifecycle callback, changed selection, or changed fixture geometry prompts the retry.
        advanceFrames(RETRY_BUDGET_MS);
        assertEquals("same geometry must be measured again and settle", 2, access.attempts.size());
        assertEquals(access.attempts.get(0), access.attempts.get(1));
        assertEquals(List.of(View.VISIBLE), stockVisibilityOnAdd);
        assertEquals(View.INVISIBLE, panel.getVisibility());
        assertEquals(2, slot.getChildCount());
        assertSame(panel, slot.getChildAt(0));
        assertTrue(slot.getChildAt(1) instanceof NativeNumberClip);
        NativeNumberClip clip = (NativeNumberClip) slot.getChildAt(1);
        assertTrue(clip.isAttachedToWindow());
        assertTrue(clip.isShown());
        assertSame(access.prepared.nativeView(), clip.getChildAt(0));
        assertEquals(1, clip.getChildCount());
        assertTrue("validate both sides of the visibility handoff", access.validationVisibility.size() >= 2);
        assertEquals(1, java.util.Collections.frequency(hooks.phases, "NATIVE_PROBE_REJECTED"));
        assertEquals(1, java.util.Collections.frequency(hooks.phases, "MOUNTED"));
        assertTrue(hooks.phases.indexOf("NATIVE_PROBE_REJECTED") < hooks.phases.indexOf("MOUNTED"));
        assertEquals(List.of(View.VISIBLE, View.INVISIBLE), access.validationVisibility.subList(0, 2));
        assertEquals(access.prepared.placement().clip(), windowBounds(clip));
        assertHostGeometry();
        assertNoButtons(root);
        assertCandidateRoute(true);
        assertEquals(1, service.creates);
        assertEquals(0, service.starts);
        assertEquals(0, service.shows);

        Rect box = windowBounds(clip), rootBox = windowBounds(root);
        // A gap passes through without reaching the native child; an actual native key gets both events.
        tap(box.left - rootBox.left + 58, box.top - rootBox.top + 16);
        assertTrue(access.touches.isEmpty());
        tap(box.left - rootBox.left + 20, box.top - rootBox.top + 16);
        assertEquals(List.of(new Touch(MotionEvent.ACTION_DOWN, 180, 40),
                new Touch(MotionEvent.ACTION_UP, 180, 40)), access.touches);

        hooks.call(WxHldService.class.getDeclaredMethod("onFinishInputView", boolean.class), service, false);
        assertEquals(1, service.finishes);
        assertEquals(View.VISIBLE, panel.getVisibility());
        assertCandidateRoute(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertStockOnly();
    }

    @Test public void wrongArchiveNeverHooksTheServiceOrProbesTheWideHost() throws Throwable {
        NativeFixture access = new NativeFixture();
        load(WRONG_ARCHIVE, access);
        assertEquals(List.of(WRONG_ARCHIVE), checkedArchives);
        assertEquals(List.of("MODULE_LOADED", "PACKAGE_READY", "ARCHIVE_REJECTED"), hooks.phases);
        assertTrue(hooks.table.isEmpty());
        assertTrue(hostRequests.isEmpty());
        assertTrue(nativeRequests.isEmpty());
        createInputView(); // Runs the real fixture original, but with no module interceptor.
        advanceFrames(RETRY_BUDGET_MS);
        assertEquals(1, service.creates);
        assertTrue(access.attempts.isEmpty());
        assertStockOnly();
        assertCandidateRoute(false);
    }

    @Test public void unavailableNativeProbeDoesNotFallBackToSyntheticButtons() throws Throwable {
        load(ARCHIVE, null);
        assertTrue(hooks.registered(createMethod()));
        assertEquals(List.of(loader), nativeRequests);
        createInputView();
        advanceFrames(RETRY_BUDGET_MS);
        assertEquals(1, service.creates);
        assertStockOnly();
        assertCandidateRoute(false);
    }

    private void load(String source, NativeNumberAccess access) {
        PackageInfo info = new PackageInfo();
        info.packageName = APP;
        info.versionName = "4.0.2";
        info.setLongVersionCode(60201L);
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = APP;
        info.applicationInfo.sourceDir = source;
        info.applicationInfo.publicSourceDir = source;
        shadowOf(root.getContext().getPackageManager()).installPackage(info);
        Module60201 module = new Module60201(path -> {
            checkedArchives.add(path);
            return ARCHIVE.equals(path);
        }, hostLoader -> {
            hostRequests.add(hostLoader);
            return new HostApi() {
                @Override public Class<?> keyboardClass() { return S1ChineseT9Keyboard.class; }
                @Override public boolean floating() { return false; }
                @Override public View selected() { return N.a.p0(); }
                @Override public Rect[] rows(View keyboard) { throw new AssertionError("legacy row lookup"); }
                @Override public void press(View keyboard, String label) { throw new AssertionError("synthetic press"); }
            };
        }, (owner, hostLoader) -> {
            assertNotNull(owner);
            nativeRequests.add(hostLoader);
            return access;
        });
        module.attachFramework(hooks.framework(), () -> {});
        module.onModuleLoaded(proxy(ModuleLoadedParam.class, (p, m, a) -> switch (m.getName()) {
            case "getProcessName" -> APP + ":hld";
            case "isSystemServer" -> false;
            default -> throw unexpected(m);
        }));
        module.onPackageReady(proxy(PackageReadyParam.class, (p, m, a) -> switch (m.getName()) {
            case "getPackageName" -> APP;
            case "getApplicationInfo" -> info.applicationInfo;
            case "getClassLoader" -> loader;
            case "getDefaultClassLoader" -> loader.getParent();
            case "isFirstPackage" -> true;
            case "getAppComponentFactory" -> null;
            default -> throw unexpected(m);
        }));
    }

    private static Method createMethod() throws NoSuchMethodException {
        return WxHldService.class.getDeclaredMethod("onCreateInputView");
    }

    private void createInputView() throws Throwable {
        service.supplyInputView(root);
        assertSame(root, hooks.call(createMethod(), service));
    }

    private void assertCandidateRoute(boolean renderAtTop) throws Throwable {
        top.w(new ArrayList<>(), 0, false, false);
        assertEquals(renderAtTop, top.rendered);
    }

    private void assertStockOnly() {
        assertEquals(View.VISIBLE, panel.getVisibility());
        assertTrue(panel.isShown());
        assertEquals(1, slot.getChildCount());
        assertSame(panel, slot.getChildAt(0));
        assertHostGeometry();
        assertNoButtons(root);
    }

    private void assertHostGeometry() {
        assertEquals(2, root.getChildCount());
        assertSame(top, root.getChildAt(0));
        assertSame(area, root.getChildAt(1));
        assertEquals(1, area.getChildCount());
        assertSame(area, keyboard.getParent());
        assertSame(windowToken, keyboard.getWindowToken());
        assertSame(slot, panel.getParent());
        assertEquals(1, keyboard.getChildCount());
        assertSame(slot, keyboard.getChildAt(0));
        assertEquals(initialKeyboard, windowBounds(keyboard));
        assertEquals(initialPanel, windowBounds(panel));
        assertTrue(keyboard.getMatrix().isIdentity());
    }

    private static void assertNoButtons(View view) {
        assertFalse("no synthetic Button anywhere, even hidden", view instanceof Button);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            assertNoButtons(group.getChildAt(i));
        }
    }

    private void advanceFrames(int millis) {
        for (int elapsed = 0; elapsed < millis; elapsed += 15) {
            idle(Math.min(15, millis - elapsed));
            traversal();
        }
    }

    private void traversal() {
        View decor = controller.get().getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 720, 960);
        // Drive the ordinary pre-draw observers without fabricating a host global-layout event.
        ViewTreeObserver observer = root.getViewTreeObserver();
        observer.dispatchOnPreDraw();
    }

    private static void idle(int millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    private static FrameLayout.LayoutParams frame(int w, int h, int left, int top) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.LEFT | Gravity.TOP);
        lp.leftMargin = left;
        lp.topMargin = top;
        return lp;
    }

    private static Rect windowBounds(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return new Rect(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
    }

    private void tap(float x, float y) {
        long down = SystemClock.uptimeMillis();
        for (int action : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { root.dispatchTouchEvent(event); } finally { event.recycle(); }
        }
    }

    private record Attempt(ViewGroup slot, int stockWidth, int stockHeight, Rect side,
                           List<Rect> protectedRegions, int minHit) {}
    private record Touch(int action, float x, float y) {}

    private final class NativeFixture implements NativeNumberAccess {
        final List<Attempt> attempts = new ArrayList<>();
        final List<Integer> validationVisibility = new ArrayList<>();
        final List<Touch> touches = new ArrayList<>();
        final List<NativeNumberBounds.Key> keys = new ArrayList<>();
        NativeNumberProbe.Prepared prepared;

        NativeFixture() {
            int y = 24;
            for (List<String> row : NativeNumberRows.ids()) {
                int x = 160;
                for (String id : row) {
                    Rect cell = new Rect(x, y, x + 56, y + 43);
                    keys.add(new NativeNumberBounds.Key(id, new Rect(cell), cell));
                    x += 62;
                }
                y += 47;
            }
        }

        @Override public List<Rect> protectedStock(View stock, Class<?> exactStockType) {
            assertSame(keyboard, stock);
            assertSame(S1ChineseT9Keyboard.class, exactStockType);
            Rect origin = windowBounds(stock);
            return List.of(new Rect(origin.left + 8, origin.top + 12, origin.left + 282, origin.top + 210));
        }

        @Override public NativeNumberProbe.Prepared measure(ViewGroup containingSlot, int stockWidth, int stockHeight,
                Rect sideInWindow, List<Rect> protectedRegions, int minHit) {
            assertSame(slot, containingSlot);
            assertEquals(WIDTH, stockWidth);
            assertEquals(HEIGHT, stockHeight);
            assertEquals(32, minHit);
            assertEquals(initialPanel, sideInWindow);
            assertTrue(protectedRegions.contains(windowBounds(top)));
            assertEquals(View.VISIBLE, panel.getVisibility());
            attempts.add(new Attempt(containingSlot, stockWidth, stockHeight, new Rect(sideInWindow),
                    protectedRegions.stream().map(Rect::new).toList(), minHit));
            if (attempts.size() == 1) return null;

            var placement = NativeNumberBounds.place(sideInWindow, stockWidth, stockHeight, protectedRegions, keys, minHit);
            Rect expectedClip = new Rect(initialPanel);
            expectedClip.inset(20, 16);
            assertNotNull(placement);
            assertEquals(expectedClip, placement.clip());
            FrameLayout nativeView = new FrameLayout(containingSlot.getContext());
            nativeView.setOnTouchListener((v, e) -> {
                touches.add(new Touch(e.getActionMasked(), e.getX(), e.getY()));
                return true;
            });
            prepared = new NativeNumberProbe.Prepared(nativeView, placement, stockWidth, stockHeight);
            return prepared;
        }

        @Override public boolean stillFits(NativeNumberProbe.Prepared data, NativeNumberClip clip,
                Rect liveSideInWindow, List<Rect> protectedRegions, int minHit) {
            validationVisibility.add(panel.getVisibility());
            assertSame(prepared, data);
            assertSame(slot, clip.getParent());
            assertEquals(initialPanel, liveSideInWindow);
            assertEquals(attempts.get(1).protectedRegions(), protectedRegions);
            assertEquals(32, minHit);
            assertEquals(data.placement().clip(), windowBounds(clip));
            assertSame(clip, data.nativeView().getParent());
            assertTrue(data.nativeView().getMatrix().isIdentity());
            int sx = data.placement().sourceX(), sy = data.placement().sourceY();
            assertEquals(new Rect(sx, sy, sx + WIDTH, sy + HEIGHT), windowBounds(data.nativeView()));
            return true;
        }

        @Override public boolean startsOnNativeKey(NativeNumberProbe.Prepared data, NativeNumberClip clip,
                float x, float y) {
            assertSame(prepared, data);
            Rect box = windowBounds(clip);
            int nativeX = box.left + (int) x - data.placement().sourceX();
            int nativeY = box.top + (int) y - data.placement().sourceY();
            return keys.stream().anyMatch(key -> key.hit().contains(nativeX, nativeY));
        }
    }

    private static AssertionError unexpected(Method method) {
        return new AssertionError("Unexpected framework call: " + method);
    }

    private static <T> T proxy(Class<T> type, InvocationHandler call) {
        Object value = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (p, m, a) -> {
            if (m.getDeclaringClass() != Object.class) return call.invoke(p, m, a);
            return switch (m.getName()) {
                case "toString" -> "Test " + type.getSimpleName();
                case "equals" -> p == a[0];
                case "hashCode" -> System.identityHashCode(p);
                default -> throw unexpected(m);
            };
        });
        return type.cast(value);
    }

    /** Records only real registrations and runs their chain around the synthetic host original. */
    private static final class Hooks {
        final Map<Method, List<XposedInterface.Hooker>> table = new HashMap<>();
        final List<String> phases = new ArrayList<>();

        boolean registered(Method method) { return table.containsKey(method); }

        XposedInterface framework() {
            return proxy(XposedInterface.class, (p, m, a) -> switch (m.getName()) {
                case "hook" -> builder((Method) a[0]);
                case "deoptimize" -> true;
                case "log" -> {
                    assertEquals(android.util.Log.INFO, a[0]);
                    assertEquals("WeType60201", a[1]);
                    assertEquals(3, a.length);
                    assertNotNull(Scene60201.State.valueOf((String) a[2]));
                    phases.add((String) a[2]);
                    yield null;
                }
                default -> throw unexpected(m);
            });
        }

        private XposedInterface.HookBuilder builder(Method target) {
            return proxy(XposedInterface.HookBuilder.class, (p, m, a) -> switch (m.getName()) {
                case "setPriority", "setExceptionMode", "setId" -> p;
                case "intercept" -> {
                    XposedInterface.Hooker hooker = (XposedInterface.Hooker) a[0];
                    List<XposedInterface.Hooker> list = table.computeIfAbsent(target, key -> new ArrayList<>());
                    list.add(hooker);
                    yield proxy(XposedInterface.HookHandle.class, (h, method, args) -> switch (method.getName()) {
                        case "getExecutable" -> target;
                        case "getId" -> null;
                        case "unhook" -> { list.remove(hooker); if (list.isEmpty()) table.remove(target); yield null; }
                        default -> throw unexpected(method);
                    });
                }
                default -> throw unexpected(m);
            });
        }

        Object call(Method target, Object receiver, Object... args) throws Throwable {
            return proceed(List.copyOf(table.getOrDefault(target, List.of())), 0, target, receiver, args);
        }

        private static Object proceed(List<XposedInterface.Hooker> chain, int i, Method target,
                Object receiver, Object[] args) throws Throwable {
            if (i == chain.size()) {
                target.setAccessible(true);
                try { return target.invoke(receiver, args); }
                catch (InvocationTargetException wrapped) { throw wrapped.getCause(); }
            }
            return chain.get(i).intercept(proxy(XposedInterface.Chain.class, (p, m, a) -> switch (m.getName()) {
                case "getThisObject" -> receiver;
                case "getExecutable" -> target;
                case "getArg" -> args[(Integer) a[0]];
                case "proceed" -> proceed(chain, i + 1, target, receiver, a == null ? args : (Object[]) a[0]);
                default -> throw unexpected(m);
            }));
        }
    }
}
