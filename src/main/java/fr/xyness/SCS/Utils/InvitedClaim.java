package fr.xyness.SCS.Utils;

import java.util.Collection;

import fr.xyness.SCS.Types.Claim;

/**
 * Which claim an accepted invitation adds the player to. The invitation keeps the claim itself, not its name: a claim
 * deleted, then another one created under the same name, must not receive the invited player.
 */
public final class InvitedClaim {

    private InvitedClaim() {}

    /**
     * The claim an invitation was sent for, if its owner still has that very claim (renamed or not).
     *
     * @param invited the claim the invitation was sent for
     * @param ownerClaims the claims the sender owns now
     * @return the claim, or null if it was deleted, sold, given or read again since (a reload makes new claims)
     */
    public static Claim stillOwned(Claim invited, Collection<Claim> ownerClaims) {
        if (invited == null || ownerClaims == null) return null;
        for (Claim claim : ownerClaims) {
            if (claim == invited) return claim;
        }
        return null;
    }
}
