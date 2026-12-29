package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

import org.bukkit.World;
import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Types.Claim;

class ClaimChunkMapTest {

    private static Claim claim(String name) {
        return new Claim(UUID.randomUUID(), new HashSet<>(), "owner", new HashSet<>(), null, name, "", new HashMap<>(), false, 0, new HashSet<>(), 0);
    }

    @Test
    void foundByCoordinatesAndByAnyChunkOfTheSamePlace() {
        World world = TestWorlds.world("world");
        Claim a = claim("a");
        ClaimChunkMap map = new ClaimChunkMap();
        map.put(TestWorlds.chunk(world, 3, -7), a);
        assertSame(a, map.getByCoords("world", 3, -7));
        assertTrue(map.containsCoords("world", 3, -7));
        // Another chunk object of the same place finds it too
        assertSame(a, map.get(TestWorlds.chunk(world, 3, -7)));
        assertTrue(map.containsKey(TestWorlds.chunk(world, 3, -7)));
    }

    @Test
    void worldsAndNeighboursAreKeptApart() {
        World world = TestWorlds.world("world");
        World nether = TestWorlds.world("world_nether");
        ClaimChunkMap map = new ClaimChunkMap();
        map.put(TestWorlds.chunk(world, 0, 0), claim("a"));
        assertNull(map.getByCoords("world_nether", 0, 0));
        assertNull(map.get(TestWorlds.chunk(nether, 0, 0)));
        assertNull(map.getByCoords("world", 0, 1));
        assertNull(map.getByCoords("world", 1, 0));
    }

    @Test
    void removedChunksAreFree() {
        World world = TestWorlds.world("world");
        ClaimChunkMap map = new ClaimChunkMap();
        map.put(TestWorlds.chunk(world, 5, 5), claim("a"));
        map.remove(TestWorlds.chunk(world, 5, 5));
        assertNull(map.getByCoords("world", 5, 5));
        assertFalse(map.containsKey(TestWorlds.chunk(world, 5, 5)));
    }

    @Test
    void removeIfClaimOnlyFreesTheChunkOfThatClaim() {
        World world = TestWorlds.world("world");
        Claim a = claim("a");
        Claim b = claim("b");
        ClaimChunkMap map = new ClaimChunkMap();
        map.put(TestWorlds.chunk(world, 1, 1), b);
        assertFalse(map.removeIfClaim(TestWorlds.chunk(world, 1, 1), a));
        assertSame(b, map.getByCoords("world", 1, 1));
        assertTrue(map.removeIfClaim(TestWorlds.chunk(world, 1, 1), b));
        assertNull(map.getByCoords("world", 1, 1));
        assertFalse(map.removeIfClaim(TestWorlds.chunk(world, 1, 1), b));
    }

    @Test
    void clearEmptiesTheIndexToo() {
        World world = TestWorlds.world("world");
        ClaimChunkMap map = new ClaimChunkMap();
        map.put(TestWorlds.chunk(world, 0, 0), claim("a"));
        map.clear();
        assertNull(map.getByCoords("world", 0, 0));
    }
}
