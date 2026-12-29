package fr.xyness.SCS.Config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import fr.xyness.SCS.ClaimMain;
import fr.xyness.SCS.SimpleClaimSystem;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

/**
 * This class handles the automatic purging of claims for players who have been offline for a set amount of time.
 */
public class ClaimPurge {

    /** The time threshold for purging claims, in milliseconds. */
    private long offlineTime;
    
    /** BukkitTask of the purge system. */
    private BukkitTask BukkitTaskPurge = null;

    /** ScheduledTask of the purge system. */
    private ScheduledTask ScheduledTaskPurge = null;
    
    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;

    /**
     * Constructor for ClaimPurge.
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public ClaimPurge(SimpleClaimSystem instance) {
        this.instance = instance;
    }

    /**
     * Checks if a player has been offline for the duration set in the configuration.
     * If true, the system will delete all their claims.
     *
     * @param target the player.
     * @return true if the player has been offline for the specified time, false otherwise.
     */
    public boolean hasBeenOfflineFor(OfflinePlayer target) {
        // Never with no threshold: every player who is offline would count, and lose their claims.
        if (offlineTime <= 0) return false;
        if (!target.isOnline()) {
            if (!target.hasPlayedBefore()) return false;
            long lastPlayed = target.getLastPlayed();
            if (lastPlayed <= 0) return false;
            long currentTime = System.currentTimeMillis();
            long timeElapsed = currentTime - lastPlayed;
            return timeElapsed > offlineTime;
        }
        return false;
    }
    
    /**
     * Stops the claim purge process.
     */
    public void stopPurge() {
        if (BukkitTaskPurge != null) {
            BukkitTaskPurge.cancel();
        }
        if (ScheduledTaskPurge != null) {
            ScheduledTaskPurge.cancel();
        }
    }

    /**
     * Starts the claim purge process.
     *
     * @param minutes the interval in minutes at which the purge should run.
     * @param time the time threshold for purging claims, as specified in the configuration.
     */
    public void startPurge(int minutes, String time) {
        int interval = convertTimeToSeconds(time);
        offlineTime = interval * 1000L;
        int ticks = minutes * 60 * 20;
        // The first pass a few minutes after the start, then every interval: with a long interval (30 days) and a
        // server restarting more often than that, the purge never ran at all.
        int firstMinutes = Math.min(minutes, 5);

        if (instance.isFolia()) {
            ScheduledTaskPurge = Bukkit.getAsyncScheduler().runAtFixedRate(instance, task -> {
                purgeClaims();
            }, firstMinutes, minutes, TimeUnit.MINUTES);
        } else {
            BukkitTaskPurge = Bukkit.getScheduler().runTaskTimerAsynchronously(instance, new Runnable() {
                @Override
                public void run() {
                    purgeClaims();
                }
            }, firstMinutes * 60L * 20L, ticks);
        }
    }

    /**
     * How often the purge runs, in minutes: a plain number is minutes, as it always was; anything else is read as a
     * duration, like auto-purge-time-without-login ("30m", "12h", "1d", "1w").
     *
     * @param raw the configured value.
     * @return the interval in minutes, or -1 when it cannot be read.
     */
    public static int checkIntervalMinutes(String raw) {
        if (raw == null || raw.isBlank()) return -1;
        String value = raw.replaceAll("\\s+", "");
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException notMinutes) {
            // a duration, below
        }
        long seconds = offlineSeconds(value);
        if (seconds <= 0) return -1;
        // At least a minute, and at most what a tick count still holds.
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE / 1200L, seconds / 60));
    }

    /**
     * Purge claims of offline players.
     */
    public void purgeClaims() {
        Map<String, String> players = purgeOwners();
        StringBuilder sb = new StringBuilder();
        if (players.isEmpty()) {
            sb.append("no claims removed.");
        } else {
            for (Map.Entry<String, String> entry : players.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                sb.append(key).append(" (").append(instance.getMain().getNumberSeparate(value)).append(" claims), ");
            }
            if (sb.length() > 0) {
                sb.setLength(sb.length() - 2);
            }
            sb.append(".");
        }
        instance.getLogger().info("Auto-purge: " + sb.toString());
    }
    
    /**
     * Purge claims manually of offline players.
     */
    public void purgeClaims(Player player) {
        Map<String, String> players = purgeOwners();
        StringBuilder sb = new StringBuilder();
        if (players.isEmpty()) {
            sb.append("no claims removed.");
        } else {
            for (Map.Entry<String, String> entry : players.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                sb.append(key).append(" (").append(instance.getMain().getNumberSeparate(value)).append(" claims), ");
            }
            if (sb.length() > 0) {
                sb.setLength(sb.length() - 2);
            }
            sb.append(".");
        }
        player.sendMessage("Auto-purge: " + sb.toString());
    }

    /**
     * Deletes the claims of every owner offline for too long. Owners are taken by account (UUID): resolved by name,
     * a name taken over by someone else after its old owner left could keep or lose the wrong claims.
     *
     * @return the purged owners' names and their claims counts
     */
    private Map<String, String> purgeOwners() {
        Map<String, String> players = new HashMap<>();
        List<UUID> owners = new ArrayList<>();
        for (UUID uuid : instance.getMain().getClaimsOwnersUUID()) {
        	if (ClaimMain.SERVER_UUID.equals(uuid)) continue;
        	OfflinePlayer p = Bukkit.getOfflinePlayer(uuid);
            if (hasBeenOfflineFor(p)) owners.add(uuid);
        }
        if (owners.isEmpty()) return players;
        // A copy of the claims first: a purge cannot be undone otherwise. No copy, no purge.
        if (!instance.getMain().backupLocalDatabase("purge")) {
        	instance.getLogger().severe("Auto-purge skipped: the claims could not be copied first.");
        	return players;
        }
        for (UUID uuid : owners) {
            int nb = instance.getMain().getPlayerClaimsCount(uuid);
            String name = instance.getMain().getPlayerClaims(uuid).stream().findFirst().map(c -> c.getOwner()).orElse(uuid.toString());
            players.put(name, String.valueOf(nb));
            instance.getMain().deleteAllClaims(uuid);
        }
        return players;
    }

    /**
     * Converts a time string from the configuration to seconds.
     *
     * @param time the time string to convert.
     * @return the equivalent time in seconds.
     */
    /**
     * Reads auto-purge-time-without-login: one or more numbers each followed by its unit ("14d", "2w", "1M", "2w 3d").
     *
     * @param raw the configured value.
     * @return the duration in seconds, or -1 when it is missing, has no unit or is zero. A value read as zero used to
     * make every offline player's claims purgeable.
     */
    public static long offlineSeconds(String raw) {
        if (raw == null) return -1;
        String value = raw.replaceAll("\\s+", "");
        if (!value.matches("(\\d+[smhdwMy])+")) return -1;
        long seconds = durationSeconds(value);
        return seconds > 0 ? seconds : -1;
    }

    public int convertTimeToSeconds(String time) {
        return (int) Math.min(Integer.MAX_VALUE, durationSeconds(time));
    }

    /**
     * Converts a time string ("5s", "5m", "5h", "5d", "5w", "5M", "5y", or several of them) to seconds.
     *
     * @param time the time string to convert.
     * @return the equivalent time in seconds.
     */
    private static long durationSeconds(String time) {
        long totalSeconds = 0;
        Pattern pattern = Pattern.compile("(\\d+)([smhdwMy])");
        Matcher matcher = pattern.matcher(time);

        while (matcher.find()) {
            long value = Long.parseLong(matcher.group(1));
            char unit = matcher.group(2).charAt(0);

            switch (unit) {
                case 's':
                    totalSeconds += value;
                    break;
                case 'm':
                    totalSeconds += value * 60;
                    break;
                case 'h':
                    totalSeconds += value * 60 * 60;
                    break;
                case 'd':
                    totalSeconds += value * 60 * 60 * 24;
                    break;
                case 'w':
                    totalSeconds += value * 60 * 60 * 24 * 7;
                    break;
                case 'M':
                    totalSeconds += value * 60 * 60 * 24 * 30;
                    break;
                case 'y':
                    totalSeconds += value * 60 * 60 * 24 * 365;
                    break;
                default:
                    break;
            }
        }

        return totalSeconds;
    }
}
