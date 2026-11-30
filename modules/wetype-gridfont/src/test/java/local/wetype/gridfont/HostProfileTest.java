package local.wetype.gridfont;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class HostProfileTest {
    @Test public void matchesOnlyVerifiedBuilds() {
        assertTrue(HostProfile.V55206.matches(55206, "3.5.2"));
        assertTrue(HostProfile.V55206.matches(55206, "3.5.2.55206"));
        assertTrue(HostProfile.V59201.matches(59201, "4.0.1"));
        assertTrue(HostProfile.V59201.matches(59201, "4.0.1.59201"));
        assertFalse(HostProfile.V55206.matches(55207, "3.5.2"));
        assertFalse(HostProfile.V55206.matches(55206, "4.0.1"));
        assertFalse(HostProfile.V55206.matches(55206, null));
        assertFalse(HostProfile.V59201.matches(55206, "3.5.2"));
    }

    @Test public void nativeLayoutLifecycleIsScopedTo59201() {
        assertEquals(new HostProfile.LayoutLifecycle("c", "h0", "e3", "P1", "f"),
                HostProfile.V59201.layoutLifecycle());
        assertNull(HostProfile.V55206.layoutLifecycle());
    }

    @Test public void associatesOnlyFromMappedCaller() {
        String owner = HostProfile.HLD + "model.N";
        StackTraceElement old = new StackTraceElement(owner, "L3", "SourceFile", 440);
        StackTraceElement recent = new StackTraceElement(owner, "Q3", "SourceFile", 462);
        assertTrue(HostProfile.V55206.candidates.isAssociationCaller(old));
        assertTrue(HostProfile.V59201.candidates.isAssociationCaller(recent));
        assertFalse(HostProfile.V59201.candidates.isAssociationCaller(old));
        assertFalse(HostProfile.V55206.candidates.isAssociationCaller(recent));
        assertFalse(HostProfile.V55206.candidates.isAssociationCaller(
                new StackTraceElement(owner, "L3", "SourceFile", 462)));
        assertFalse(HostProfile.V55206.candidates.isAssociationCaller(
                new StackTraceElement(HostProfile.HLD + "utils.E0", "L3", "SourceFile", 440)));
    }
}
