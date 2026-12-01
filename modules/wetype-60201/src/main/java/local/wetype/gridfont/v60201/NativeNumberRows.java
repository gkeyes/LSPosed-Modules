package local.wetype.gridfont.v60201;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Selects original KeyData objects from a private copy of the audited 60201 S4 template. */
final class NativeNumberRows {
    private static final List<List<String>> STOCK = List.of(
            List.of("S4_recycleview", "S4_key_1", "S4_key_2", "S4_key_3", "delete"),
            List.of("S4_key_4", "S4_key_5", "S4_key_6", "space"),
            List.of("S4_key_7", "S4_key_8", "S4_key_9", "emoji"),
            List.of("symbol", "back", "S4_key_0", "dot", "enter"));
    private static final List<List<String>> DIGITS = List.of(
            List.of("S4_key_1", "S4_key_2", "S4_key_3"),
            List.of("S4_key_4", "S4_key_5", "S4_key_6"),
            List.of("S4_key_7", "S4_key_8", "S4_key_9"),
            List.of("dot", "S4_key_0", "delete"));

    private NativeNumberRows() {}

    static List<List<String>> ids() { return DIGITS; }

    /** Null means an unverified native schema. Never read labels or create a replacement key. */
    static <K> List<List<K>> select(List<? extends List<? extends K>> stock, Function<K, String> keyId) {
        if (stock == null || stock.size() != STOCK.size()) return null;
        Map<String, K> byId = new HashMap<>();
        for (int i = 0; i < STOCK.size(); i++) {
            List<? extends K> nativeRow = stock.get(i);
            List<String> expected = STOCK.get(i);
            if (nativeRow == null || nativeRow.size() != expected.size()) return null;
            for (int j = 0; j < expected.size(); j++) {
                K key = nativeRow.get(j);
                String id = expected.get(j);
                if (key == null || !id.equals(keyId.apply(key)) || byId.put(id, key) != null) return null;
            }
        }
        List<List<K>> result = new ArrayList<>(DIGITS.size());
        for (List<String> row : DIGITS) {
            List<K> keys = new ArrayList<>(row.size());
            for (String id : row) keys.add(byId.get(id));
            result.add(keys);
        }
        return result;
    }
}
