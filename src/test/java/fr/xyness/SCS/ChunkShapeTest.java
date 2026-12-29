package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.bukkit.Chunk;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Types.CustomSet;

/** The chunk shape checks of ClaimMain (adding or removing a chunk, merging claims) and its settings string helpers. */
class ChunkShapeTest {

    private final ClaimMain main = new ClaimMain(null);
    private final World world = TestWorlds.world("world");

    private Chunk c(int x, int z) {
        return TestWorlds.chunk(world, x, z);
    }

    @Test
    void zeroOrOneChunkIsConnected() {
        assertTrue(main.areChunksConnected(Set.of()));
        assertTrue(main.areChunksConnected(Set.of(c(4, 4))));
    }

    @Test
    void sidesConnectCornersDoNot() {
        assertTrue(main.areChunksConnected(Set.of(c(0, 0), c(1, 0), c(1, 1), c(1, 2))));
        assertFalse(main.areChunksConnected(Set.of(c(0, 0), c(1, 1))));
        assertFalse(main.areChunksConnected(Set.of(c(0, 0), c(1, 0), c(5, 5))));
    }

    @Test
    void anUShapeIsConnected() {
        assertTrue(main.areChunksConnected(Set.of(c(0, 0), c(0, 1), c(0, 2), c(1, 2), c(2, 2), c(2, 1), c(2, 0))));
    }

    @Test
    void adjacencyBetweenTwoClaims() {
        CustomSet<Chunk> other = new CustomSet<>();
        other.add(c(2, 0));
        assertTrue(main.isAnyChunkAdjacentBetweenSets(Set.of(c(0, 0), c(1, 0)), other));
        assertFalse(main.isAnyChunkAdjacentBetweenSets(Set.of(c(0, 0)), other));
        CustomSet<Chunk> diagonal = new CustomSet<>();
        diagonal.add(c(1, 1));
        assertFalse(main.isAnyChunkAdjacentBetweenSets(Set.of(c(0, 0)), diagonal));
        CustomSet<Chunk> elsewhere = new CustomSet<>();
        elsewhere.add(TestWorlds.chunk(TestWorlds.world("world_nether"), 1, 0));
        assertFalse(main.isAnyChunkAdjacentBetweenSets(Set.of(c(0, 0)), elsewhere));
    }

    @Test
    void settingsStringHelpers() {
        assertEquals("10x1", ClaimMain.replaceCharAt("1001", 2, 'x'));
        assertEquals("101", ClaimMain.removeCharAt("1001", 1));
        assertEquals("01", ClaimMain.removeCharsAtIndices("10011", new ArrayList<>(List.of(0, 2, 4))));
    }
}
