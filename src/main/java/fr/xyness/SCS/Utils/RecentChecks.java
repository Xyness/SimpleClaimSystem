package fr.xyness.SCS.Utils;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Remembers, per player, when something was last fetched from the network (the skin, from Mojang or GeyserMC), so
 * that a player who joins again soon after does not cost a new request.
 */
public final class RecentChecks {

    private final long ttlMillis;
    private final LongSupplier clock;
    private final Map<UUID, Long> lastCheck = new ConcurrentHashMap<>();

    /**
     * @param ttlMillis how long a check stays recent
     */
    public RecentChecks(long ttlMillis) {
        this(ttlMillis, System::currentTimeMillis);
    }

    /**
     * @param ttlMillis how long a check stays recent
     * @param clock the time in milliseconds (tests give their own)
     */
    public RecentChecks(long ttlMillis, LongSupplier clock) {
        this.ttlMillis = ttlMillis;
        this.clock = clock;
    }

    /**
     * Whether a check is due for this player; if it is, it counts as done now. Two calls at the same moment never
     * both get true.
     *
     * @param id the player
     * @return true if the last check is older than the delay, or there was none
     */
    public boolean tryStart(UUID id) {
        long now = clock.getAsLong();
        boolean[] due = {false};
        lastCheck.compute(id, (k, last) -> {
            if (last == null || now - last >= ttlMillis) {
                due[0] = true;
                return now;
            }
            return last;
        });
        return due[0];
    }

    /** Forgets every check: the next one of each player is due. */
    public void clear() {
        lastCheck.clear();
    }
}
