package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.ClaimNames;

class ClaimNamesTest {

    /** The buyer's claims, by name: a name is free when none of them has it, case ignored. */
    private static Predicate<String> buyerHas(String... names) {
        Set<String> taken = new java.util.HashSet<>();
        for (String n : names) taken.add(n.toLowerCase());
        return name -> !taken.contains(name.toLowerCase());
    }

    @Test
    void aBoughtClaimKeepsItsName() {
        assertEquals("Farm", ClaimNames.forNewOwner("Farm", 0, buyerHas()));
        assertEquals("Farm", ClaimNames.forNewOwner("Farm", 4, buyerHas("claim-0", "Base")));
    }

    @Test
    void aNameTheBuyerHasTakesTheFirstFreeNumber() {
        assertEquals("Farm-2", ClaimNames.forNewOwner("Farm", 3, buyerHas("farm")));
        assertEquals("Farm-4", ClaimNames.forNewOwner("Farm", 3, buyerHas("Farm", "Farm-2", "FARM-3")));
    }

    @Test
    void aNumberedNameFollowsTheBuyersNumbering() {
        assertEquals("claim-0", ClaimNames.forNewOwner("claim-7", 0, buyerHas()));
        assertEquals("claim-2", ClaimNames.forNewOwner("claim-0", 2, buyerHas("claim-0", "claim-1")));
    }

    @Test
    void onlyNumbersMakeANumberedName() {
        assertTrue(ClaimNames.isNumbered("claim-12"));
        assertFalse(ClaimNames.isNumbered("claim-north"));
        assertFalse(ClaimNames.isNumbered("Farm"));
    }
}
