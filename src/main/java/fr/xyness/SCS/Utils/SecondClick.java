package fr.xyness.SCS.Utils;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * A menu button that acts only on a second click within a few seconds: the first click arms it, the second one,
 * on the same button and in time, confirms. Used for the menus' Unclaim button.
 */
public final class SecondClick {

    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<UUID, Armed> armed = new ConcurrentHashMap<>();

    private record Armed(String target, long until) {}

    /**
     * @param windowMillis how long the button waits for the second click
     */
    public SecondClick(long windowMillis) {
        this(windowMillis, System::currentTimeMillis);
    }

    /**
     * @param windowMillis how long the button waits for the second click
     * @param clock the time in milliseconds (tests give their own)
     */
    public SecondClick(long windowMillis, LongSupplier clock) {
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    /**
     * A click on the button for this target (a claim's name).
     *
     * @param player the player who clicked
     * @param target what the button acts on
     * @return true if it is the second click on the same target within the window (the button is then disarmed),
     *         false if it is the first one (the button is armed for this target)
     */
    public boolean click(UUID player, String target) {
        long now = clock.getAsLong();
        Armed before = armed.remove(player);
        if (before != null && before.target().equals(target) && now <= before.until()) return true;
        armed.put(player, new Armed(target, now + windowMillis));
        return false;
    }

    /**
     * @param player the player
     * @param target what the button acts on
     * @return true if the button is still armed for this target
     */
    public boolean isArmed(UUID player, String target) {
        Armed a = armed.get(player);
        return a != null && a.target().equals(target) && clock.getAsLong() <= a.until();
    }

    /** Forgets the armed button of a player (they left, or the menu closed). */
    public void forget(UUID player) {
        armed.remove(player);
    }

    /** @return the window, in milliseconds */
    public long windowMillis() {
        return windowMillis;
    }
}
