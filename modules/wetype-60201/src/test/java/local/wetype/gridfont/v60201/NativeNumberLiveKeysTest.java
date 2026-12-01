package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.graphics.Rect;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NativeNumberLiveKeysTest {
    static class Drawer { private final Map<String, Key> P = new HashMap<>(); }
    static final class NumberDrawer extends Drawer {}
    static final class StockDrawer extends Drawer {}
    static final class Key {
        final Drawer drawer;
        final String id;
        final Rect paint = new Rect(1, 2, 40, 44), hit = new Rect(0, 0, 42, 46);
        boolean visible = true;
        Key(Drawer drawer, String id) { this.drawer = drawer; this.id = id; }
        public Drawer W() { return drawer; }
        public String K() { return id; }
        public boolean q0() { return visible; }
        public Rect t() { return paint; }
        public Rect F() { return hit; }
        public float Z() { return 3f; }
    }

    private static void populate(Drawer drawer) {
        for (var row : NativeNumberRows.ids()) for (String id : row) drawer.P.put(id, new Key(drawer, id));
    }

    @Test public void observesActualHostRectanglesWithoutRewritingThem() throws Exception {
        var reader = new NativeNumberLiveKeys(NumberDrawer.class, Drawer.class, Key.class);
        Drawer drawer = new NumberDrawer();
        populate(drawer);
        var snapshot = reader.snapshot(drawer, 200, -1);
        assertEquals(new Rect(201, 1, 240, 43), snapshot.get(0).draw());
        assertEquals(new Rect(200, -1, 242, 45), snapshot.get(0).hit());
        assertEquals(3f, snapshot.get(0).bottomShadow(), 0f);
        assertEquals(new Rect(1, 2, 40, 44), drawer.P.get("S4_key_1").paint);
        assertNull(reader.snapshot(drawer, Integer.MAX_VALUE, 0));
    }

    @Test public void includesAllVisibleStockKeysRatherThanOnlyTheRowSamples() throws Exception {
        var reader = new NativeNumberLiveKeys(NumberDrawer.class, Drawer.class, Key.class);
        Drawer stock = new StockDrawer();
        populate(stock);
        Key third = new Key(stock, "S1_key_3_copy");
        third.paint.offset(72, 0);
        third.hit.offset(72, 0);
        stock.P.put(third.id, third);
        var blocked = reader.protectedKeys(stock, StockDrawer.class, 100, 20);
        assertEquals(13, blocked.size());
        org.junit.Assert.assertTrue(blocked.contains(new Rect(172, 20, 214, 67)));
        assertNull(reader.protectedKeys(stock, Drawer.class, 100, 20));
    }

    @Test public void refusesAnExtraHostKeyAHiddenKeyOrAKeyFromAnotherDrawer() throws Exception {
        var reader = new NativeNumberLiveKeys(NumberDrawer.class, Drawer.class, Key.class);
        Drawer drawer = new NumberDrawer();
        populate(drawer);
        drawer.P.put("S4_key_1_copy", new Key(drawer, "S4_key_1_copy"));
        assertNull(reader.snapshot(drawer, 0, 0));
        drawer.P.remove("S4_key_1_copy");
        drawer.P.get("S4_key_1").visible = false;
        assertNull(reader.snapshot(drawer, 0, 0));
        drawer.P.put("S4_key_1", new Key(new NumberDrawer(), "S4_key_1"));
        assertNull(reader.snapshot(drawer, 0, 0));
    }
}
