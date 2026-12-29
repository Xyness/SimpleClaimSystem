package fr.xyness.SCS.Utils;

import java.util.Collection;
import java.util.UUID;

/**
 * The members limit of a claim ({@code max-members}). The owner is stored among a claim's members, but the limit
 * counts the other players only: {@code max-members: 2} lets an owner add two players.
 */
public final class MemberLimit {

    private MemberLimit() {}

    /**
     * @param members the claim's members, the owner possibly among them
     * @param owner the claim's owner
     * @return how many members the claim has besides its owner
     */
    public static int membersBesidesOwner(Collection<UUID> members, UUID owner) {
        int n = members.size();
        return owner != null && members.contains(owner) ? n - 1 : n;
    }

    /**
     * @param members the claim's members, the owner possibly among them
     * @param owner the claim's owner
     * @param max the limit, 0 for no limit
     * @return true if one more player can be added
     */
    public static boolean canAddOne(Collection<UUID> members, UUID owner, int max) {
        return max == 0 || membersBesidesOwner(members, owner) < max;
    }
}
