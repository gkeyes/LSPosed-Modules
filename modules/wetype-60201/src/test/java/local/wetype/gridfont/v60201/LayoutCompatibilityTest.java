package local.wetype.gridfont.v60201;

import java.lang.reflect.Method;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class LayoutCompatibilityTest {
    // Key roles from the supplied S4 landscape asset, without any theme data.
    private static final String TEMPLATE = "{\"keys\":[[{\"id\":[\"S4_recycleview\",\"S4_recycleview\",\"S4_recycleview\"]},{\"id\":[\"S4_key_1\",\"S4_key_1\",\"S4_key_1\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_2\",\"S4_key_2\",\"S4_key_2\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_3\",\"S4_key_3\",\"S4_key_3\"],\"type\":[1,1,1]},{\"id\":[\"delete\",\"delete\",\"delete\"],\"type\":[2,2,2],\"touchFunctionCode\":[1,1,1]}],[{\"id\":[\"S4_key_4\",\"S4_key_4\",\"S4_key_4\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_5\",\"S4_key_5\",\"S4_key_5\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_6\",\"S4_key_6\",\"S4_key_6\"],\"type\":[1,1,1]},{\"id\":[\"space\",\"space\",\"space\"],\"touchFunctionCode\":[6,6,6],\"type\":[2,2,2]}],[{\"id\":[\"S4_key_7\",\"S4_key_7\",\"S4_key_7\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_8\",\"S4_key_8\",\"S4_key_8\"],\"type\":[1,1,1]},{\"id\":[\"S4_key_9\",\"S4_key_9\",\"S4_key_9\"],\"type\":[1,1,1]},{\"id\":[\"emoji\",\"emoji\",\"emoji\"],\"type\":[2,2,2],\"touchFunctionCode\":[22,22,22]}],[{\"id\":[\"symbol\",\"symbol\",\"symbol\"],\"type\":[2,2,2],\"touchFunctionCode\":[4,4,4]},{\"id\":[\"back\",\"back\",\"back\"],\"type\":[2,2,2],\"touchFunctionCode\":[24,24,24]},{\"id\":[\"S4_key_0\",\"S4_key_0\",\"S4_key_0\"],\"type\":[1,1,1]},{\"id\":[\"dot\",\"dot\",\"dot\"],\"type\":[1,1,1]},{\"id\":[\"enter\",\"enter\",\"enter\"],\"type\":[2,2,2],\"touchFunctionCode\":[2,2,2]}]]}";

    private boolean accepted(JSONObject template) throws Exception {
        Method matches = Build60201.class.getDeclaredMethod("layoutMatches", JSONObject.class, boolean.class);
        matches.setAccessible(true);
        return (boolean) matches.invoke(null, template, true);
    }

    @Test public void acceptsDifferentAppearanceAndRejectsChangedNativeAction() throws Exception {
        JSONObject template = new JSONObject(TEMPLATE);
        JSONObject delete = template.getJSONArray("keys").getJSONArray(0).getJSONObject(4);
        delete.put("width", new JSONArray("[148,222,148]"));
        delete.put("bgCorner", new JSONArray("[8,8,8]"));
        assertTrue(accepted(template));
        delete.getJSONArray("touchFunctionCode").put(1, 6);
        assertFalse(accepted(template));
    }

    @Test public void rejectsIncompleteNumericLayout() throws Exception {
        JSONObject template = new JSONObject(TEMPLATE);
        template.getJSONArray("keys").getJSONArray(3).remove(2);
        assertFalse(accepted(template));
    }
}
