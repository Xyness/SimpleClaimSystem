package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.RadiusLimits;

class RadiusLimitsTest {

    @Test
    void radiusWithinTheCap() {
        assertTrue(RadiusLimits.isRadiusAllowed(0));
        assertTrue(RadiusLimits.isRadiusAllowed(1));
        assertTrue(RadiusLimits.isRadiusAllowed(RadiusLimits.MAX_CLAIM_RADIUS));
    }

    @Test
    void negativeOrHugeRadiusRefused() {
        assertFalse(RadiusLimits.isRadiusAllowed(-1));
        assertFalse(RadiusLimits.isRadiusAllowed(RadiusLimits.MAX_CLAIM_RADIUS + 1));
        assertFalse(RadiusLimits.isRadiusAllowed(3000));
        assertFalse(RadiusLimits.isRadiusAllowed(Integer.MAX_VALUE));
    }

    @Test
    void chunksOfARadius() {
        assertEquals(1, RadiusLimits.chunksInRadius(0));
        assertEquals(9, RadiusLimits.chunksInRadius(1));
        assertEquals(16641, RadiusLimits.chunksInRadius(64));
    }
}
