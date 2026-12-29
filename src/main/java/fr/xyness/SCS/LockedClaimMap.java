package fr.xyness.SCS;

import java.util.function.Predicate;

import fr.xyness.SCS.Types.Claim;

/**
 * The claim map put in use when the claims could not be read at the start: every chunk of a world where claims are
 * used belongs to one locked claim that allows nothing. Until the claims are read, nothing is left open and nothing
 * can be claimed (a chunk that looks free could be someone's).
 */
class LockedClaimMap extends ClaimChunkMap {

    private static final long serialVersionUID = 1L;

    /** The claim every chunk belongs to meanwhile. */
    private final transient Claim locked;

    /** Whether claims are used in a world, by its name. */
    private final transient Predicate<String> managedWorld;

    LockedClaimMap(Claim locked, Predicate<String> managedWorld) {
        this.locked = locked;
        this.managedWorld = managedWorld;
    }

    @Override
    Claim getByCoords(String world, int x, int z) {
        return world != null && managedWorld.test(world) ? locked : null;
    }

    @Override
    boolean containsCoords(String world, int x, int z) {
        return world != null && managedWorld.test(world);
    }
}
