package local.wetype.gridfont.v60201;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class NativeNumberRowsTest {
    private record Key(String id) {}

    private static List<List<Key>> template() {
        List<List<Key>> rows = new ArrayList<>();
        for (String row : List.of("S4_recycleview S4_key_1 S4_key_2 S4_key_3 delete",
                "S4_key_4 S4_key_5 S4_key_6 space", "S4_key_7 S4_key_8 S4_key_9 emoji",
                "symbol back S4_key_0 dot enter")) {
            List<Key> keys = new ArrayList<>();
            for (String id : row.split(" ")) keys.add(new Key(id));
            rows.add(keys);
        }
        return rows;
    }

    @Test public void selectsSameNativeModelsRatherThanConstructingLookalikeKeys() {
        var stock = template();
        var digits = NativeNumberRows.select(stock, Key::id);
        assertEquals(NativeNumberRows.ids(), digits.stream().map(row -> row.stream().map(Key::id).toList()).toList());
        assertSame(stock.get(0).get(1), digits.get(0).get(0));
        assertSame(stock.get(3).get(3), digits.get(3).get(0));
        assertSame(stock.get(3).get(2), digits.get(3).get(1));
        assertSame(stock.get(0).get(4), digits.get(3).get(2));
        assertEquals(List.of(5, 4, 4, 5), stock.stream().map(List::size).toList());
    }

    @Test public void unknownVersionShapeOrDuplicatesNeverProduceASubstitute() {
        var stock = template();
        stock.get(0).set(1, stock.get(0).get(2));
        assertNull(NativeNumberRows.select(stock, Key::id));
        stock = template();
        stock.get(3).remove(1);
        assertNull(NativeNumberRows.select(stock, Key::id));
        stock = template();
        stock.get(3).set(1, new Key("unknown_function"));
        assertNull(NativeNumberRows.select(stock, Key::id));
    }
}
