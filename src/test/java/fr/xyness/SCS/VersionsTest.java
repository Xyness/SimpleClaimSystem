package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.Versions;

class VersionsTest {

    @Test
    void newerOnlyWhenAbove() {
        assertTrue(Versions.isNewer("1.13.7", "1.13.6"));
        assertTrue(Versions.isNewer("1.14", "1.13.6"));
        assertTrue(Versions.isNewer("2.0.0", "1.13.6"));
        assertTrue(Versions.isNewer("1.13.10", "1.13.9"));
    }

    @Test
    void sameOrOlderIsNotAnUpdate() {
        assertFalse(Versions.isNewer("1.13.6", "1.13.6"));
        assertFalse(Versions.isNewer("1.13.6.0", "1.13.6"));
        assertFalse(Versions.isNewer("1.13.5", "1.13.6"));
        assertFalse(Versions.isNewer("1.9", "1.13.6"));
    }

    @Test
    void nothingPublishedIsNotAnUpdate() {
        assertFalse(Versions.isNewer(null, "1.13.6"));
        assertFalse(Versions.isNewer("", "1.13.6"));
        assertFalse(Versions.isNewer("  ", "1.13.6"));
    }
}
