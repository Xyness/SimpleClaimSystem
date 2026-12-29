package fr.xyness.SCS;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Chunk;

import fr.xyness.SCS.Types.Claim;

/**
 * Chunk-keyed claim map that also maintains a parallel coordinate index (world name, x, z).
 * This lets claims be looked up by coordinates without touching the chunk system,
 * so lookups are safe from any thread (including off the region thread on Folia).
 */
class ClaimChunkMap extends ConcurrentHashMap<Chunk, Claim> {

    private static final long serialVersionUID = 1L;

    /**
     * A chunk's place, as the key of the index. A record and not a "world;x;z" string: a lookup (several per event)
     * no longer builds a string and hashes its characters, the world name's hash is kept by the name itself.
     */
    private record CoordKey(String world, int x, int z) {}

    /** Parallel index: (world, x, z) -> claim. */
    private final Map<CoordKey, Claim> byCoords = new ConcurrentHashMap<>();

    private static CoordKey coordKey(String world, int x, int z) {
        return new CoordKey(world, x, z);
    }

    @Override
    public Claim put(Chunk chunk, Claim claim) {
        byCoords.put(coordKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()), claim);
        return super.put(chunk, claim);
    }

    @Override
    public Claim remove(Object chunk) {
        if (chunk instanceof Chunk) {
            Chunk c = (Chunk) chunk;
            byCoords.remove(coordKey(c.getWorld().getName(), c.getX(), c.getZ()));
        }
        return super.remove(chunk);
    }

    /**
     * By coordinates for any chunk, a real one or a {@code SafeChunk}: a lookup never needs the chunk itself,
     * and on Folia getting the real one from another region's thread throws.
     */
    @Override
    public Claim get(Object key) {
        if (key instanceof Chunk c) return c.getWorld() == null ? null : getByCoords(c.getWorld().getName(), c.getX(), c.getZ());
        return super.get(key);
    }

    @Override
    public boolean containsKey(Object key) {
        if (key instanceof Chunk c) return c.getWorld() != null && containsCoords(c.getWorld().getName(), c.getX(), c.getZ());
        return super.containsKey(key);
    }

    @Override
    public void clear() {
        byCoords.clear();
        super.clear();
    }

    /**
     * Removes a chunk only while it still belongs to that claim: a stale caller (an old chunks menu, a second
     * removal of the same chunk) never frees a chunk another claim holds now.
     *
     * @param chunk the chunk, as the claim holds it (a real chunk, never a {@code SafeChunk})
     * @param claim the claim it must belong to
     * @return true if the chunk was that claim's and is free now
     */
    boolean removeIfClaim(Chunk chunk, Claim claim) {
        if (chunk == null || chunk.getWorld() == null) return false;
        if (!byCoords.remove(coordKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()), claim)) return false;
        super.remove(chunk, claim);
        return true;
    }

    /**
     * Gets the claim at the given chunk coordinates.
     *
     * @param world the world name
     * @param x     the chunk X coordinate
     * @param z     the chunk Z coordinate
     * @return the claim, or null if none
     */
    Claim getByCoords(String world, int x, int z) {
        return byCoords.get(coordKey(world, x, z));
    }

    /**
     * Whether a claim exists at the given chunk coordinates.
     *
     * @param world the world name
     * @param x     the chunk X coordinate
     * @param z     the chunk Z coordinate
     * @return true if a claim exists there
     */
    boolean containsCoords(String world, int x, int z) {
        return byCoords.containsKey(coordKey(world, x, z));
    }
}
