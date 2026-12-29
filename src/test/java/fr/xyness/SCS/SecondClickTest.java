package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.SecondClick;

class SecondClickTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final SecondClick button = new SecondClick(5000, now::get);
    private final UUID player = UUID.randomUUID();

    @Test
    void oneClickNeverConfirms() {
        assertFalse(button.click(player, "home"));
        assertTrue(button.isArmed(player, "home"));
    }

    @Test
    void aSecondClickInTimeConfirms() {
        button.click(player, "home");
        now.addAndGet(4000);
        assertTrue(button.click(player, "home"));
        assertFalse(button.isArmed(player, "home"));
    }

    @Test
    void aLateSecondClickOnlyArmsAgain() {
        button.click(player, "home");
        now.addAndGet(5001);
        assertFalse(button.click(player, "home"));
        now.addAndGet(1000);
        assertTrue(button.click(player, "home"));
    }

    @Test
    void anotherClaimDoesNotConfirm() {
        button.click(player, "home");
        assertFalse(button.click(player, "farm"));
        assertTrue(button.click(player, "farm"));
    }

    @Test
    void anotherPlayerDoesNotConfirm() {
        button.click(player, "home");
        assertFalse(button.click(UUID.randomUUID(), "home"));
    }
}
