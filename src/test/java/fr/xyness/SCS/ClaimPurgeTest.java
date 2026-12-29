package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Config.ClaimPurge;

class ClaimPurgeTest {

    @Test
    void durations() {
        assertEquals(14L * 24 * 3600, ClaimPurge.offlineSeconds("14d"));
        assertEquals(2L * 7 * 24 * 3600, ClaimPurge.offlineSeconds("2w"));
        assertEquals(90L * 60, ClaimPurge.offlineSeconds("90m"));
    }

    @Test
    void unreadableDurationsAreNotZero() {
        // A value read as 0 would purge every offline player at once
        assertTrue(ClaimPurge.offlineSeconds("") <= 0);
        assertTrue(ClaimPurge.offlineSeconds("abc") <= 0);
        assertTrue(ClaimPurge.offlineSeconds("0d") <= 0);
    }

    @Test
    void checkIntervals() {
        assertEquals(60, ClaimPurge.checkIntervalMinutes("60"));
        assertEquals(30, ClaimPurge.checkIntervalMinutes("30m"));
        assertEquals(24 * 60, ClaimPurge.checkIntervalMinutes("1d"));
        assertEquals(-1, ClaimPurge.checkIntervalMinutes(""));
        assertEquals(-1, ClaimPurge.checkIntervalMinutes(null));
    }
}
