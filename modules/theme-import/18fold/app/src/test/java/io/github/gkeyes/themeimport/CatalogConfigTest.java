package io.github.gkeyes.themeimport;

import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class CatalogConfigTest {
    @Test public void freshInstallEnablesEveryCatalogOption() {
        var options = CatalogConfig.readOptions(Map.of());
        assertEquals(9, CatalogConfig.Option.values().length);
        for (CatalogConfig.Option option : CatalogConfig.Option.values()) {
            assertTrue(option.key, option.defaultEnabled);
            assertTrue(option.key, options.contains(option));
        }
    }

    @Test public void savedOptOutsSurviveAndInvalidValuesUseDefaults() {
        for (CatalogConfig.Option option : CatalogConfig.Option.values()) {
            var options = CatalogConfig.readOptions(Map.of(option.key, false));
            assertFalse(option.key, options.contains(option));
            assertEquals(8, options.size());
        }
        assertEquals(9, CatalogConfig.readOptions(Map.of("home_theme", "false", "obsolete_key", false)).size());
    }
}
