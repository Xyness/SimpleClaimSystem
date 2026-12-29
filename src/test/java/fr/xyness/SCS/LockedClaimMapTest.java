package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Types.Claim;

class LockedClaimMapTest {

    private static Claim locked() {
        return new Claim(UUID.randomUUID(), new HashSet<>(), "*", new HashSet<>(), null, "locked", "", new HashMap<>(), false, 0, new HashSet<>(), 0);
    }

    @Test
    void everyChunkOfAManagedWorldIsTaken() {
        Claim claim = locked();
        LockedClaimMap map = new LockedClaimMap(claim, w -> !w.equals("disabled_world"));
        assertSame(claim, map.getByCoords("world", 0, 0));
        assertSame(claim, map.getByCoords("world_nether", -1234, 5678));
        assertTrue(map.containsCoords("world", 10, -10));
    }

    @Test
    void worldsWithoutClaimsStayFree() {
        LockedClaimMap map = new LockedClaimMap(locked(), w -> !w.equals("disabled_world"));
        assertNull(map.getByCoords("disabled_world", 0, 0));
        assertFalse(map.containsCoords("disabled_world", 0, 0));
        assertNull(map.getByCoords(null, 0, 0));
    }
}
