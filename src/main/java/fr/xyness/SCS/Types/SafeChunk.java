package fr.xyness.SCS.Types;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * A chunk known by its world and its coordinates only, to look a claim up without touching the chunk system.
 *
 * <p>On Folia, {@code Location#getChunk()} and {@code Block#getChunk()} throw "Async chunk retrieval" on a
 * thread that does not own that chunk: a projectile, a piston, a liquid, a dispenser or a teleport at a region's
 * border. Claims are found by world and coordinates ({@code ClaimChunkMap} keeps that index), so this is all a
 * lookup needs. Only {@link #getWorld()}, {@link #getX()}, {@link #getZ()}, equality and hashing answer; anything
 * else would need the real chunk and throws.</p>
 */
public final class SafeChunk implements Chunk {

    private final World world;
    private final int x;
    private final int z;

    private SafeChunk(World world, int x, int z) {
        this.world = world;
        this.x = x;
        this.z = z;
    }

    /** The chunk a location is in, without loading or touching it. */
    public static Chunk of(Location location) {
        return new SafeChunk(location.getWorld(), location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    /** The chunk a block is in, without loading or touching it. */
    public static Chunk of(Block block) {
        return new SafeChunk(block.getWorld(), block.getX() >> 4, block.getZ() >> 4);
    }

    @Override
    public World getWorld() {
        return world;
    }

    @Override
    public int getX() {
        return x;
    }

    @Override
    public int getZ() {
        return z;
    }

    /** Equal to any chunk, real or not, of the same world and coordinates. */
    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Chunk chunk)) return false;
        return chunk.getX() == x && chunk.getZ() == z && chunk.getWorld() != null && world != null
                && chunk.getWorld().getUID().equals(world.getUID());
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (world == null ? 0 : world.getUID().hashCode()) + x) + z;
    }

    @Override
    public String toString() {
        return "SafeChunk{" + (world == null ? "?" : world.getName()) + "," + x + "," + z + "}";
    }

    private UnsupportedOperationException unsupported(String what) {
        return new UnsupportedOperationException("SafeChunk." + what + " needs the real chunk (" + this + ")");
    }

    @Override
    public org.bukkit.block.Block getBlock(int a0, int a1, int a2) {
        throw unsupported("getBlock");
    }

    @Override
    public org.bukkit.ChunkSnapshot getChunkSnapshot() {
        throw unsupported("getChunkSnapshot");
    }

    @Override
    public org.bukkit.ChunkSnapshot getChunkSnapshot(boolean a0, boolean a1, boolean a2) {
        throw unsupported("getChunkSnapshot");
    }

    @Override
    public org.bukkit.ChunkSnapshot getChunkSnapshot(boolean a0, boolean a1, boolean a2, boolean a3) {
        throw unsupported("getChunkSnapshot");
    }

    @Override
    public boolean isEntitiesLoaded() {
        throw unsupported("isEntitiesLoaded");
    }

    @Override
    public org.bukkit.entity.Entity[] getEntities() {
        throw unsupported("getEntities");
    }

    @Override
    public org.bukkit.block.BlockState[] getTileEntities(boolean a0) {
        throw unsupported("getTileEntities");
    }

    @Override
    public java.util.Collection<org.bukkit.block.BlockState> getTileEntities(java.util.function.Predicate<? super org.bukkit.block.Block> a0, boolean a1) {
        throw unsupported("getTileEntities");
    }

    @Override
    public boolean isGenerated() {
        throw unsupported("isGenerated");
    }

    @Override
    public boolean isLoaded() {
        throw unsupported("isLoaded");
    }

    @Override
    public boolean load(boolean a0) {
        throw unsupported("load");
    }

    @Override
    public boolean load() {
        throw unsupported("load");
    }

    @Override
    public boolean unload(boolean a0) {
        throw unsupported("unload");
    }

    @Override
    public boolean unload() {
        throw unsupported("unload");
    }

    @Override
    public boolean isSlimeChunk() {
        throw unsupported("isSlimeChunk");
    }

    @Override
    public boolean isForceLoaded() {
        throw unsupported("isForceLoaded");
    }

    @Override
    public void setForceLoaded(boolean a0) {
        throw unsupported("setForceLoaded");
    }

    @Override
    public boolean addPluginChunkTicket(org.bukkit.plugin.Plugin a0) {
        throw unsupported("addPluginChunkTicket");
    }

    @Override
    public boolean removePluginChunkTicket(org.bukkit.plugin.Plugin a0) {
        throw unsupported("removePluginChunkTicket");
    }

    @Override
    public java.util.Collection<org.bukkit.plugin.Plugin> getPluginChunkTickets() {
        throw unsupported("getPluginChunkTickets");
    }

    @Override
    public long getInhabitedTime() {
        throw unsupported("getInhabitedTime");
    }

    @Override
    public void setInhabitedTime(long a0) {
        throw unsupported("setInhabitedTime");
    }

    @Override
    public boolean contains(org.bukkit.block.data.BlockData a0) {
        throw unsupported("contains");
    }

    @Override
    public boolean contains(org.bukkit.block.Biome a0) {
        throw unsupported("contains");
    }

    @Override
    public org.bukkit.Chunk.LoadLevel getLoadLevel() {
        throw unsupported("getLoadLevel");
    }

    @Override
    public java.util.Collection<org.bukkit.generator.structure.GeneratedStructure> getStructures() {
        throw unsupported("getStructures");
    }

    @Override
    public java.util.Collection<org.bukkit.generator.structure.GeneratedStructure> getStructures(org.bukkit.generator.structure.Structure a0) {
        throw unsupported("getStructures");
    }

    @Override
    public org.bukkit.persistence.PersistentDataContainer getPersistentDataContainer() {
        throw unsupported("getPersistentDataContainer");
    }
}
