package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.MemberLimit;

class MemberLimitTest {

    private static final UUID OWNER = UUID.randomUUID();

    private static Set<UUID> ownerAnd(int others) {
        Set<UUID> members = new HashSet<>();
        members.add(OWNER);
        for (int i = 0; i < others; i++) members.add(UUID.randomUUID());
        return members;
    }

    @Test
    void theOwnerIsNotCounted() {
        assertEquals(0, MemberLimit.membersBesidesOwner(ownerAnd(0), OWNER));
        assertEquals(2, MemberLimit.membersBesidesOwner(ownerAnd(2), OWNER));
    }

    @Test
    void aLimitOfTwoAllowsTwoPlayers() {
        assertTrue(MemberLimit.canAddOne(ownerAnd(0), OWNER, 2));
        assertTrue(MemberLimit.canAddOne(ownerAnd(1), OWNER, 2));
        assertFalse(MemberLimit.canAddOne(ownerAnd(2), OWNER, 2));
    }

    @Test
    void aClaimWithoutItsOwnerAmongMembersCountsEveryone() {
        Set<UUID> members = ownerAnd(2);
        members.remove(OWNER);
        assertFalse(MemberLimit.canAddOne(members, OWNER, 2));
        assertTrue(MemberLimit.canAddOne(members, OWNER, 3));
    }

    @Test
    void zeroMeansNoLimit() {
        assertTrue(MemberLimit.canAddOne(ownerAnd(500), OWNER, 0));
    }
}
