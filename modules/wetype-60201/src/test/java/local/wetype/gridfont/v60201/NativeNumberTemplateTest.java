package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class NativeNumberTemplateTest {
    static final class Config {
        int gravity = 2;
        public void setGravity(Integer gravity) { this.gravity = gravity; }
    }
    static final class Key {
        final String id;
        final Integer type, function;
        final Object nativeDrawerStyle;
        Key(String id, Integer type, Integer function, Object nativeDrawerStyle) {
            this.id = id; this.type = type; this.function = function; this.nativeDrawerStyle = nativeDrawerStyle;
        }
        public String getId() { return id; }
        public Integer getType() { return type; }
        public Integer getTouchFunctionCode() { return function; }
        Key copy() { return new Key(id, type, function, nativeDrawerStyle); }
    }
    static final class Data {
        final Config config = new Config();
        final Key defaults = new Key("default", 1, 0, null);
        boolean shallow;
        Data capturedCopy;
        List<List<Key>> keys;
        Data(List<List<Key>> keys) { this.keys = keys; }
        public Config getConfig() { return config; }
        public Key getKeyDefaultConfig() { return defaults; }
        public List<List<Key>> getKeys() { return keys; }
        public void setKeys(List<List<Key>> keys) { this.keys = keys; }
        public Data deepCopy() {
            List<List<Key>> next = new ArrayList<>();
            for (List<Key> row : keys) {
                List<Key> copy = new ArrayList<>();
                for (Key key : row) copy.add(shallow ? key : key.copy());
                next.add(copy);
            }
            return capturedCopy = new Data(next);
        }
    }

    private static NativeNumberTemplate bridge() throws ReflectiveOperationException {
        return new NativeNumberTemplate(Data.class, Config.class, Key.class);
    }

    private static Data stock(int deleteCode) {
        List<List<Key>> rows = new ArrayList<>();
        for (String row : List.of("S4_recycleview S4_key_1 S4_key_2 S4_key_3 delete",
                "S4_key_4 S4_key_5 S4_key_6 space", "S4_key_7 S4_key_8 S4_key_9 emoji", "symbol back S4_key_0 dot enter")) {
            List<Key> keys = new ArrayList<>();
            for (String id : row.split(" ")) {
                boolean del = "delete".equals(id);
                keys.add(new Key(id, del ? 2 : 1, del ? deleteCode : 0, new Object()));
            }
            rows.add(keys);
        }
        return new Data(rows);
    }

    @Test public void onlyThePrivateNativeCopyLosesSymbolsAndRetainsNativeStyleAndFunction() throws Exception {
        Data in = stock(1), out = (Data) bridge().project(in);
        assertSame(in.capturedCopy, out);
        assertNotSame(in.config, out.config);
        assertEquals(2, in.config.gravity);
        assertEquals(1, out.config.gravity);
        assertNotSame(in.defaults, out.defaults);
        assertEquals(List.of(5, 4, 4, 5), in.keys.stream().map(List::size).toList());
        assertEquals(NativeNumberRows.ids(), out.keys.stream().map(row -> row.stream().map(Key::getId).toList()).toList());
        Key originalDelete = in.keys.get(0).get(4), clonedDelete = out.keys.get(3).get(2);
        assertNotSame(originalDelete, clonedDelete);
        assertSame(originalDelete.nativeDrawerStyle, clonedDelete.nativeDrawerStyle);
        assertEquals(Integer.valueOf(1), clonedDelete.getTouchFunctionCode());
    }

    @Test public void refusesAliasingOrNonDeleteActionBeforeWritingAnything() throws Exception {
        NativeNumberTemplate bridge = bridge();
        Data in = stock(1);
        in.shallow = true;
        assertNull(bridge.project(in));
        assertSame(in.keys.get(0).get(1), in.capturedCopy.keys.get(0).get(1));
        Data wrong = stock(5);
        assertNull(bridge.project(wrong));
        assertEquals(List.of(5, 4, 4, 5), wrong.capturedCopy.keys.stream().map(List::size).toList());
        assertNull(bridge.project(new Object()));
    }
}
