package local.wetype.gridfont.v60201;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.tencent.wetype.plugin.hld.key.d;
import com.tencent.wetype.plugin.hld.keyboard.s;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S1ChineseT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.S8DoublePinT9Keyboard;
import com.tencent.wetype.plugin.hld.keyboard.selfdraw.j;
import com.tencent.wetype.plugin.hld.model.N;
import com.tencent.wetype.plugin.hld.model.i0;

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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Calls the shipping binder; only the far side of its Java reflection boundary is a fixture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w640dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class HostKeys60201Test {
    private static final String[] IDS = {"S1_key_2", "S1_key_4", "S1_key_7", "space"};
    private static final String BACKSPACE = "\u232b";
    private static final String FLOAT = "com.tencent.wetype.plugin.hld.float.f";
    private static final String TEMPLATE = "com/tencent/wetype/plugin/hld/fl0at/f";

    /** Java forbids 'float' in source package names; the VM permits it in binary names. */
    private static final class HostLoader extends ClassLoader {
        private final boolean wrongModeDescriptor;

        HostLoader(boolean wrongModeDescriptor) {
            super(HostKeys60201Test.class.getClassLoader());
            this.wrongModeDescriptor = wrongModeDescriptor;
        }

        // Define exactly one binary name here; Android, S1 and every other class share the parent.
        @Override protected synchronized Class<?> loadClass(String name, boolean resolve)
                throws ClassNotFoundException {
            if (!FLOAT.equals(name)) return super.loadClass(name, resolve);
            Class<?> type = findLoadedClass(name);
            if (type == null) type = defineMode(name);
            if (resolve) resolveClass(type);
            return type;
        }

        private Class<?> defineMode(String name) throws ClassNotFoundException {
            try (InputStream in = getParent().getResourceAsStream(TEMPLATE + ".class")) {
                if (in == null) throw new ClassNotFoundException("missing test class: " + TEMPLATE);
                // ISO-8859-1 is a byte-for-byte mapping. Replace only equal-length ASCII entries
                // in this tiny template, including the descriptor of the self-typed singleton.
                String pool = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                if (!pool.contains(TEMPLATE)) throw new ClassNotFoundException("wrong class template");
                pool = pool.replace(TEMPLATE, FLOAT.replace('.', '/'));
                if (wrongModeDescriptor) pool = pool.replace("()Z", "()I"); // same ireturn bytecode
                byte[] bytes = pool.getBytes(StandardCharsets.ISO_8859_1);
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    private HostKeys keys;
    private ActivityController<Activity> controller;
    private FrameLayout root;
    private S1ChineseT9Keyboard s1;
    private d sink;
    private Object floatManager;
    private int globalCallsBefore;

    @Before public void bindAndAttach() throws Exception {
        globalCallsBefore = d.a.fixtureCalls();
        i0.a.fixturePendingUnits = i0.a.fixtureStateReads = 0;
        i0.a.fixtureRejectRead = false;
        HostLoader loader = new HostLoader(false);
        keys = new HostKeys(loader); // exactly the Module60201 production constructor
        Class<?> mode = Class.forName(FLOAT, true, loader);
        assertSame(loader, mode.getClassLoader());
        floatManager = mode.getField("a").get(null);
        assertFalse(keys.floating());
        assertSame(S1ChineseT9Keyboard.class, keys.keyboardClass());

        controller = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = controller.get();
        root = new FrameLayout(activity);
        s1 = new S1ChineseT9Keyboard(activity);
        root.addView(s1, new FrameLayout.LayoutParams(560, 240));
        activity.setContentView(root);
        controller.windowFocusChanged(true);
        drain();
        root.measure(View.MeasureSpec.makeMeasureSpec(560, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 560, 240);
        assertTrue(s1.isAttachedToWindow());
        assertTrue(s1.isShown());
        assertEquals(560, s1.getWidth());
        assertEquals(240, s1.getHeight());
        installCaps(s1);
        sink = d.fixtureReceiver();
        s1.fixtureListener = sink;
    }

    @After public void release() {
        if (controller != null) controller.pause().stop().destroy();
        i0.a.fixtureRejectRead = false;
        i0.a.fixturePendingUnits = i0.a.fixtureStateReads = 0;
        assertEquals("a press escaped to the process-global listener", globalCallsBefore, d.a.fixtureCalls());
    }

    private static void drain() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(750));
    }

    private static Rect[] installCaps(S1ChineseT9Keyboard view) {
        Rect[] caps = {new Rect(190, 5, 270, 50), new Rect(102, 60, 182, 111),
                new Rect(101, 120, 180, 170), new Rect(61, 185, 438, 237)};
        for (int i = 0; i < IDS.length; i++) view.fixtureModels.put(IDS[i], new j(view, caps[i]));
        return caps;
    }

    @Test public void usesOriginalS1CapBoundsAndOnlySpaceY() {
        Rect[] caps = installCaps(s1);
        Rect originalSpace = new Rect(caps[3]);
        Rect[] rows;
        s previous = N.a.selected; // the wide tests' same N.a.p0():s fixture
        try {
            N.a.selected = s1;
            View current = keys.selected();
            assertSame(s1, current);
            rows = keys.rows(current);
            N.a.selected = null;
            assertNull("selection must not be cached", keys.selected());
        } finally {
            N.a.selected = previous;
        }
        assertEquals(Arrays.asList(IDS), s1.fixtureLookups); // u1(id, false); true reads id + "_copy"
        assertNotNull(rows);
        assertEquals(4, rows.length);
        for (int i = 0; i < 3; i++) {
            assertEquals(caps[i], rows[i]); // j.t(), not the larger j.F() touch box
            assertNotSame(caps[i], rows[i]);
        }
        assertEquals(new Rect(101, 185, 180, 237), rows[3]);
        assertNotSame(caps[3], rows[3]);
        assertEquals("must not resize the host space key", originalSpace, caps[3]);
    }

    @Test public void rejectsMissingForeignOrMalformedKeyGeometry() {
        s1.fixtureModels.remove("space");
        assertNull(keys.rows(s1));
        Rect[] caps = installCaps(s1);
        S1ChineseT9Keyboard other = new S1ChineseT9Keyboard(controller.get());
        s1.fixtureModels.put(IDS[1], new j(other, caps[1])); // correct class and sizes, wrong W()
        assertNull(keys.rows(s1));
        caps = installCaps(s1);
        caps[2].top = caps[1].bottom - 1;
        assertNull(keys.rows(s1));
        caps = installCaps(s1);
        caps[0].right = s1.getWidth() + 1;
        assertNull(keys.rows(s1));
        caps = installCaps(s1);
        caps[1].right = caps[0].left + 1;
        assertNull(keys.rows(s1));
    }

    @Test public void dispatchesEveryAsciiDigitAndDotOnceToCurrentListener() {
        String symbols = "0123456789.";
        for (int i = 0; i < symbols.length(); i++) {
            String symbol = symbols.substring(i, i + 1);
            keys.press(s1, symbol);
            assertEquals(i + 1, sink.fixtureCalls());
            assertEquals(symbol, sink.fixtureText.get(i).a);
        }
        drain();
        assertEquals(symbols.length(), sink.fixtureText.size());
        assertEquals(0, sink.fixtureFunctions);
        assertEquals(symbols.length(), s1.fixtureListenerReads);
    }

    private void assertDeleteDelivery(int target, int totalFunctions) {
        assertEquals(totalFunctions, sink.fixtureFunctions);
        assertEquals(1, sink.fixtureLastCode); // key.d.O(function code 1, payload), NOT wa.f.a(1)
        assertNotNull(sink.fixtureLastArgument);
        assertSame(s.a.class, sink.fixtureLastArgument.getClass());
        s.a arg = (s.a) sink.fixtureLastArgument;
        assertEquals("delete target", target, arg.b());
        assertEquals("one unit", 1, arg.a());
        assertSame("Last (short release)", s.b.c, arg.c());
    }

    @Test public void composingBackspaceSendsOnePendingRelease() {
        i0.a.fixturePendingUnits = 1; // removing this unit changes C3() to true immediately
        sink.fixtureEditorUnits = 4;
        keys.press(s1, BACKSPACE);
        drain();
        assertDeleteDelivery(1, 1);
        assertEquals(0, i0.a.fixturePendingUnits);
        assertEquals(4, sink.fixtureEditorUnits);
        assertTrue(sink.fixtureText.isEmpty());
    }

    @Test public void plainBackspaceSendsOneEditorRelease() {
        i0.a.fixturePendingUnits = 0;
        sink.fixtureEditorUnits = 4;
        keys.press(s1, BACKSPACE);
        drain();
        assertDeleteDelivery(2, 1);
        assertEquals(0, i0.a.fixturePendingUnits);
        assertEquals(3, sink.fixtureEditorUnits);
        assertTrue(sink.fixtureText.isEmpty());
    }

    @Test public void stateReadFailureDoesNotGuessDeleteTarget() {
        i0.a.fixturePendingUnits = 2;
        sink.fixtureEditorUnits = 4;
        i0.a.fixtureRejectRead = true;
        keys.press(s1, BACKSPACE);
        drain();
        assertTrue(i0.a.fixtureStateReads > 0);
        assertEquals(0, sink.fixtureCalls());
        assertEquals(2, i0.a.fixturePendingUnits);
        assertEquals(4, sink.fixtureEditorUnits);
    }

    @Test public void postActionFailureNeverRetriesTextOrEitherDelete() {
        sink.fixtureThrowAfterAction = true;
        sink.fixtureEditorUnits = 4;
        i0.a.fixturePendingUnits = 1;
        keys.press(s1, ".");
        keys.press(s1, BACKSPACE);
        drain();
        assertDeleteDelivery(1, 1);
        assertEquals(0, i0.a.fixturePendingUnits);
        assertEquals(4, sink.fixtureEditorUnits);
        keys.press(s1, BACKSPACE);
        drain();
        assertDeleteDelivery(2, 2);
        assertEquals(3, sink.fixtureEditorUnits);
        assertEquals(1, sink.fixtureText.size());
        assertEquals(".", sink.fixtureText.get(0).a);
    }

    /** Implements the declared interface and even spells the methods the same, but is not key.d. */
    public static final class Lookalike implements wa.f {
        int calls;
        @Override public void a(int ignored) { calls++; }
        public void Q(wa.h ignored) { calls++; }
        public void O(int ignored, Object payload) { calls++; }
    }

    @Test public void wrongListenerAndNullNeverFallBackToPreviousOrGlobal() {
        keys.press(s1, "1");
        d replacement = d.fixtureReceiver();
        s1.fixtureListener = replacement;
        keys.press(s1, "2");
        Lookalike unrelated = new Lookalike();
        s1.fixtureListener = unrelated;
        keys.press(s1, "3");
        keys.press(s1, BACKSPACE);
        s1.fixtureListener = null;
        keys.press(s1, ".");
        keys.press(s1, BACKSPACE);
        drain();
        assertEquals(0, unrelated.calls);
        assertEquals(1, sink.fixtureCalls());
        assertEquals("1", sink.fixtureText.get(0).a);
        assertEquals(1, replacement.fixtureCalls());
        assertEquals("2", replacement.fixtureText.get(0).a);
    }

    @Test public void s8AndDetachedKeyboardsNeverDispatch() {
        keys.press(s1, "8"); // warm the valid route before hiding/detaching the *same* receiver
        s1.setVisibility(View.INVISIBLE);
        keys.press(s1, "5");
        s1.setVisibility(View.VISIBLE);
        root.removeView(s1);
        assertFalse(s1.isAttachedToWindow());
        keys.press(s1, ".");
        keys.press(s1, BACKSPACE);

        S8DoublePinT9Keyboard s8 = new S8DoublePinT9Keyboard(controller.get());
        root.addView(s8, new FrameLayout.LayoutParams(560, 240));
        s8.layout(0, 0, 560, 240);
        installCaps(s8);
        s8.fixtureListener = sink;
        assertTrue(s8.isAttachedToWindow());
        assertTrue(s8.isShown());
        assertNull(keys.rows(s8));
        keys.press(s8, "7");
        keys.press(s8, BACKSPACE);
        drain();
        assertEquals(1, sink.fixtureCalls());
        assertEquals("8", sink.fixtureText.get(0).a);
    }

    @Test public void floatingUnknownModeAndThrowingGetterNeverDispatch() throws Exception {
        Class<?> mode = floatManager.getClass();
        mode.getField("fixtureFloating").setBoolean(floatManager, true);
        assertTrue(keys.floating());
        keys.press(s1, "3");
        keys.press(s1, BACKSPACE);
        mode.getField("fixtureFloating").setBoolean(floatManager, false);
        mode.getField("fixtureRejectRead").setBoolean(floatManager, true);
        assertTrue(keys.floating());
        keys.press(s1, "4");
        keys.press(s1, BACKSPACE);
        mode.getField("fixtureRejectRead").setBoolean(floatManager, false);
        assertFalse(keys.floating());
        s1.fixtureRejectListenerRead = true;
        keys.press(s1, ".");
        keys.press(s1, BACKSPACE);
        drain();
        assertEquals(0, sink.fixtureCalls());
    }

    @Test public void unsupportedLabelsNeverDispatch() {
        for (String label : new String[]{null, "", "12", "A", "\uff10", "\u0661", "\uff0e", ",", "\b"}) {
            keys.press(s1, label);
        }
        drain();
        assertEquals(0, sink.fixtureCalls());
    }

    @Test public void wrongReturnDescriptorUnderRealClassNamePreventsBinding() throws Exception {
        HostLoader drifted = new HostLoader(true);
        Class<?> type = Class.forName(FLOAT, false, drifted);
        assertEquals(FLOAT, type.getName());
        assertEquals(int.class, type.getDeclaredMethod("V").getReturnType());
        assertThrows(ReflectiveOperationException.class, () -> new HostKeys(drifted));
        assertEquals(0, sink.fixtureCalls());
    }
}
