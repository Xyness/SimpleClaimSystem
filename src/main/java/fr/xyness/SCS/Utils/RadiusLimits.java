package fr.xyness.SCS.Utils;

/**
 * The limits of a radius claim (/claim <radius>) that hold whatever the player's own limit.
 */
public final class RadiusLimits {

    private RadiusLimits() {}

    /** The largest radius of a radius claim: (2 x 64 + 1)^2 = 16,641 chunks. */
    public static final int MAX_CLAIM_RADIUS = 64;

    /**
     * Whether a radius claim may have this radius at all: not negative, and not above {@link #MAX_CLAIM_RADIUS}.
     *
     * @param radius the radius asked for
     * @return true if it is allowed
     */
    public static boolean isRadiusAllowed(int radius) {
        return radius >= 0 && radius <= MAX_CLAIM_RADIUS;
    }

    /**
     * The number of chunks of a square of that radius around a chunk.
     *
     * @param radius the radius
     * @return (2 x radius + 1)^2
     */
    public static int chunksInRadius(int radius) {
        int side = 2 * radius + 1;
        return side * side;
    }
}
