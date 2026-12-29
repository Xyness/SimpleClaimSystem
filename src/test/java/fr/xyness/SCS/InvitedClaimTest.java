package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Utils.InvitedClaim;

class InvitedClaimTest {

    private static final UUID OWNER = UUID.randomUUID();

    private static Claim claim(String name) {
        return new Claim(OWNER, new HashSet<>(), "owner", new HashSet<>(), null, name, "", new HashMap<>(), false, 0, new HashSet<>(), 0);
    }

    @Test
    void theInvitedClaimStillOwnedIsJoined() {
        Claim home = claim("home");
        assertSame(home, InvitedClaim.stillOwned(home, List.of(claim("farm"), home)));
    }

    @Test
    void aRenamedClaimIsStillTheSameClaim() {
        Claim home = claim("home");
        home.setName("base");
        assertSame(home, InvitedClaim.stillOwned(home, List.of(home)));
    }

    @Test
    void aNewClaimUnderTheSameNameIsNotJoined() {
        Claim deleted = claim("home");
        Claim recreated = claim("home");
        assertNull(InvitedClaim.stillOwned(deleted, List.of(recreated)));
    }

    @Test
    void aClaimSoldOrDeletedIsNotJoined() {
        assertNull(InvitedClaim.stillOwned(claim("home"), List.of()));
        assertNull(InvitedClaim.stillOwned(claim("home"), null));
        assertNull(InvitedClaim.stillOwned(null, List.of(claim("home"))));
    }
}
