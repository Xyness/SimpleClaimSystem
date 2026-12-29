package fr.xyness.SCS;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import fr.xyness.SCS.API.Listeners.ClaimCreateEvent;
import fr.xyness.SCS.API.Listeners.UnclaimEvent;
import fr.xyness.SCS.API.Listeners.UnclaimallEvent;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Types.CustomSet;
import fr.xyness.SCS.Types.SafeChunk;
import fr.xyness.SCS.Types.WorldMode;
import fr.xyness.SCS.Utils.ClaimNames;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

import me.ryanhamshire.GriefPrevention.GriefPrevention;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

public class ClaimMain {
	
    /**
     * List of claims by chunk (also keeps a parallel coordinate index for thread-safe lookups). A reload builds a new
     * one and puts it here in one step: the claims read before keep protecting their chunks until then.
     */
    private volatile ClaimChunkMap listClaims = new ClaimChunkMap();

    /** Mapping of player uuid to their claims (replaced with {@link #listClaims} by a reload). */
    private volatile Map<UUID, CustomSet<Claim>> playerClaims = new ConcurrentHashMap<>();

    /**
     * Shared by the tasks that change claims (each holds it while it changes them in memory and in the database),
     * taken alone by a reload while it reads every claim again and puts them in place: a change is either in what the
     * reload reads, or made on what it put in place, never lost between the two.
     */
    private final ReentrantReadWriteLock claimsLock = new ReentrantReadWriteLock();
    
    /** Key UUID for protected areas */
    public static final UUID SERVER_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    /** Mapping of players to their original locations. */
    private final Map<Player, Location> playerLocations = new ConcurrentHashMap<>();

    /** Mapping of players to their active Bukkit tasks. */
    private final Map<Player, BukkitTask> activeTasks = new ConcurrentHashMap<>();

    /** Mapping of players to their active Folia tasks. */
    private final Map<Player, ScheduledTask> activeFoliaTasks = new ConcurrentHashMap<>();
    
    /** Set of chunks particles */
    private CustomSet<Chunk> chunksParticles = new CustomSet<>();

    /**
     * Held while claims are created, get a chunk or change hands: the check that a chunk is still free, the new
     * claim's number and the write go together, so two players never get the same chunk or the same claim name.
     */
    private final Object claimWriteLock = new Object();

    /** Chunks being paid for right now ("world;x;z"): a second player cannot pay for one of them meanwhile. */
    private final Set<String> reservedChunks = new HashSet<>();

    /** True while the claims could not be read since the start: every chunk counts as claimed meanwhile. */
    private volatile boolean claimsLocked = false;

    /** The number of claims the last load could not read (their chunks are protected, see {@link #newLockedClaim}). */
    private volatile int unreadableClaims = 0;

    /** Claims being bought right now: one purchase at a time per claim. */
    private final Set<Claim> salesInProgress = ConcurrentHashMap.newKeySet();

    /**
     * Claims of worlds that were not loaded when the claims were read, by world name. They are registered when
     * their world loads (a world manager enabled after this plugin), never by creating the world here: a deleted
     * world would be generated again.
     */
    private volatile Map<String, List<PendingClaim>> pendingWorldClaims = new ConcurrentHashMap<>();

    /** A claim waiting for its world: what its owner's numbering and names must still count, and how to register it. */
    private record PendingClaim(UUID owner, int id, String name, Consumer<World> register) {}

    /** The claims a load read: by chunk, by owner, and the ones waiting for their world. */
    private record ClaimMaps(ClaimChunkMap byChunk, Map<UUID, CustomSet<Claim>> byOwner, Map<String, List<PendingClaim>> pending) {}

    /** Whether World#getChunkAt(x, z, false) answers here (it does on Paper, Folia, and Spigot since 1.19.4). */
    private static volatile boolean lazyChunks = hasLazyChunks();

    /** Set of command arguments for /claim. */
    private CustomSet<String> commandArgsClaim = new CustomSet<>(Set.of("add", "autoclaim", "automap", "list",
            "map", "members", "remove", "see", "setdesc", "setname", "setspawn", "settings", 
            "tp", "chat", "ban", "unban", "bans", "owner", "autofly", "fly", "merge", "sell",
            "cancel", "addchunk", "removechunk", "chunks", "main", "kick", "autounclaim", "autoaddchunk", "autodelchunk",
            "accept", "deny", "cancelinv"));

    /** Set of command arguments for /scs. */
    private CustomSet<String> commandArgsScs = new CustomSet<>(Set.of("reload", "config-reload", "transfer", "list", "player", "group", "forceunclaim", "setowner", "set-lang", 
            "reset-all-player-claims-settings", "reset-all-admin-claims-settings", "admin", "setexpulsionlocation"));

    /** Set of command arguments for /parea. */
    private CustomSet<String> commandArgsParea = new CustomSet<>(Set.of("setdesc", "settings", "setname", "members", "tp",
            "list", "ban", "unban", "bans", "add", "remove", "unclaim", "main", "kick"));

    
    /** Instance of instance. */
    private SimpleClaimSystem instance;
    
    /**
     * Constructor for 
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public ClaimMain(SimpleClaimSystem instance) {
    	this.instance = instance;
    }

    /**
     * Runs a task that changes claims on the plugin's own threads, holding {@link #claimsLock} shared: it only waits
     * while a reload reads the claims again. The task never needs the server thread, so a caller there may wait for
     * it (the API's synchronous methods do).
     *
     * @param task the task
     * @return its result, once done
     */
    private <T> CompletableFuture<T> claimTask(Supplier<T> task) {
    	return instance.supplyAsync(() -> {
    		claimsLock.readLock().lock();
    		try {
    			return task.get();
    		} finally {
    			claimsLock.readLock().unlock();
    		}
    	});
    }

    /** Fills the statement's parameters for one claim's row. */
    private interface ClaimRowBinder {
    	void bind(PreparedStatement statement, Claim claim) throws SQLException;
    }

    /**
     * Runs one statement per claim, all in one transaction: every row is changed or none is.
     *
     * @param sql the statement
     * @param claims the claims, one row each
     * @param binder fills the statement for a claim
     */
    private void updateEachInOneTransaction(String sql, Collection<Claim> claims, ClaimRowBinder binder) throws SQLException {
    	if (claims.isEmpty()) return;
    	try (Connection connection = instance.getDataSource().getConnection()) {
    		connection.setAutoCommit(false);
    		try (PreparedStatement statement = connection.prepareStatement(sql)) {
    			for (Claim claim : claims) {
    				binder.bind(statement, claim);
    				statement.addBatch();
    			}
    			statement.executeBatch();
    			connection.commit();
    		} catch (SQLException e) {
    			connection.rollback();
    			throw e;
    		} finally {
    			connection.setAutoCommit(true);
    		}
    	}
    }

    /** The claims of an owner, as a copy, without adding an empty entry for an owner who has none. */
    private List<Claim> ownerClaimsCopy(UUID owner) {
    	CustomSet<Claim> claims = playerClaims.get(owner);
    	return claims == null ? new ArrayList<>() : new ArrayList<>(claims);
    }

    /**
     * A copy of the default settings of the config, each role its own map: a claim that changes one of them never
     * changes the defaults or another claim.
     *
     * @return the default settings, by role
     */
    private Map<String, LinkedHashMap<String, Boolean>> copyDefaultPermissions() {
    	Map<String, LinkedHashMap<String, Boolean>> copy = new HashMap<>();
    	instance.getSettings().getDefaultValues().forEach((role, perms) -> copy.put(role, new LinkedHashMap<>(perms)));
    	return copy;
    }

    /** Whether this server has World#getChunkAt(x, z, generate). */
    private static boolean hasLazyChunks() {
    	try {
    		World.class.getMethod("getChunkAt", int.class, int.class, boolean.class);
    		return true;
    	} catch (NoSuchMethodException | RuntimeException e) {
    		return false;
    	}
    }
    
    /**
     * Clears all maps and variables.
     */
    public void clearAll() {
        playerClaims.clear();
        playerLocations.clear();
        listClaims.clear();
        pendingWorldClaims.clear();
        salesInProgress.clear();
        synchronized (reservedChunks) {
        	reservedChunks.clear();
        }
        activeTasks.values().forEach(t -> t.cancel());
        activeTasks.clear();
        if(instance.isFolia()) {
        	activeFoliaTasks.values().forEach(t -> t.cancel());
        	activeFoliaTasks.clear();
        }
    }
    
    /**
     * Clear data for a player.
     * 
     * @param player The player to clear data for.
     */
    public void clearDataForPlayer(Player player) {
    	playerLocations.remove(player);
    	pendingPurchases.remove(player.getUniqueId());
    	BukkitTask task = activeTasks.remove(player);
    	if (task != null) task.cancel();
    	if(instance.isFolia()) {
    		ScheduledTask foliaTask = activeFoliaTasks.remove(player);
    		if (foliaTask != null) foliaTask.cancel();
    	}
    }

    /**
     * The chunk at these coordinates, without loading or generating it. The server hands out a chunk that only knows
     * its world and coordinates, equal to (and hashed like) the one a loaded chunk gives, so it can be kept in a
     * claim. Where that method does not exist (old Spigot), the chunk is fetched as before.
     *
     * @param world the world
     * @param x the chunk X coordinate
     * @param z the chunk Z coordinate
     * @return the chunk
     */
    public static Chunk chunkAt(World world, int x, int z) {
    	if (lazyChunks) {
    		try {
    			Chunk chunk = world.getChunkAt(x, z, false);
    			if (chunk != null) return chunk;
    		} catch (LinkageError | UnsupportedOperationException e) {
    			lazyChunks = false;
    		}
    	}
    	return world.getChunkAt(x, z);
    }

    /**
     * The chunk a location is in, without loading it: see {@link #chunkAt(World, int, int)}.
     *
     * @param location the location
     * @return the chunk
     */
    public static Chunk chunkAt(Location location) {
    	return chunkAt(location.getWorld(), location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    /**
     * Key of a chunk by world and coordinates.
     *
     * @param chunk the chunk
     * @return "world;x;z"
     */
    private static String coordKey(Chunk chunk) {
    	return chunk.getWorld().getName() + ";" + chunk.getX() + ";" + chunk.getZ();
    }

    /**
     * Reserves chunks for a claim being paid for: none of them may be claimed or reserved already. Released with
     * {@link #releaseChunks(Collection)} once the claim is written or given up, so two players never pay for the
     * same chunk.
     *
     * @param chunks the chunks
     * @return true if they are reserved for the caller
     */
    public boolean reserveChunks(Collection<Chunk> chunks) {
    	synchronized (reservedChunks) {
    		for (Chunk c : chunks) {
    			if (listClaims.containsKey(c) || reservedChunks.contains(coordKey(c))) return false;
    		}
    		for (Chunk c : chunks) {
    			reservedChunks.add(coordKey(c));
    		}
    		return true;
    	}
    }

    /**
     * Releases chunks reserved by {@link #reserveChunks(Collection)}.
     *
     * @param chunks the chunks
     */
    public void releaseChunks(Collection<Chunk> chunks) {
    	synchronized (reservedChunks) {
    		for (Chunk c : chunks) {
    			reservedChunks.remove(coordKey(c));
    		}
    	}
    }

    /**
     * Formats an amount of money like the plugin's messages do.
     *
     * @param price the amount
     * @return the formatted amount
     */
    public String formatMoney(double price) {
    	return getPrice(String.valueOf((double) Math.round(price * 100.0) / 100.0));
    }

    /**
     * Takes {@code price} from the player on their own thread, the economy's answer checked, then runs {@code paid}
     * there. When the economy refuses (the balance was spent since it was checked) or the player left before, nothing
     * is taken, {@code unpaid} runs to release what was reserved, and the player is told what is missing. Nothing to
     * pay: {@code paid} runs at once, on the calling thread.
     *
     * @param player the player who pays
     * @param price the price
     * @param paid what to do once paid
     * @param unpaid what to do when not paid
     */
    public void chargeThen(Player player, double price, Runnable paid, Runnable unpaid) {
    	if (price <= 0) {
    		paid.run();
    		return;
    	}
    	instance.executeEntitySync(player, () -> {
    		boolean taken;
    		try {
    			taken = instance.getVault().withdraw(player, price);
    		} catch (Throwable t) {
    			instance.getLogger().severe("The economy failed to take " + price + " from " + player.getName() + ": " + t.getMessage());
    			taken = false;
    		}
    		if (!taken) {
    			unpaid.run();
    			double missing = price - instance.getVault().getPlayerBalance(player);
    			if (missing > 0) {
    				player.sendMessage(instance.getLanguage().getMessage("buy-but-not-enough-money-claim").replace("%missing-price%", formatMoney(missing)).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
    			} else {
    				player.sendMessage(instance.getLanguage().getMessage("error"));
    			}
    			return;
    		}
    		paid.run();
    	}, unpaid);
    }

    /**
     * Gives back money taken for something that could not be done. The deposit goes to the account (UUID), on the
     * server thread; a refused deposit is written in the console with the amount, for an administrator to settle.
     *
     * @param playerId the player's UUID
     * @param playerName the player's name (for the console)
     * @param amount the amount
     * @param what what failed (for the console)
     */
    public void refund(UUID playerId, String playerName, double amount, String what) {
    	if (amount <= 0) return;
    	instance.executeSync(() -> {
    		boolean given;
    		try {
    			given = instance.getVault().deposit(Bukkit.getOfflinePlayer(playerId), amount);
    		} catch (Throwable t) {
    			given = false;
    		}
    		if (!given) {
    			instance.getLogger().severe(what + " failed and its " + amount + " could not be given back to " + playerName + " (" + playerId + "): the economy refused the deposit.");
    		}
    	});
    }

    /**
     * Runs {@code task} for every online player standing in one of {@code chunks}, on that player's own thread (their
     * region on Folia, the main thread elsewhere): the chunk they stand in is theirs to read there, and their fly and
     * weather are theirs to change. A region task at a location read earlier could find the player gone elsewhere.
     *
     * @param chunks the chunks
     * @param task what to do with each player and the chunk they stand in
     */
    public void forPlayersIn(Set<Chunk> chunks, BiConsumer<Player, Chunk> task) {
    	if (instance.isFolia()) {
    		Bukkit.getOnlinePlayers().forEach(p -> p.getScheduler().run(instance, t -> {
    			Chunk c = p.getLocation().getChunk();
    			if (chunks.contains(c)) task.accept(p, c);
    		}, null));
    		return;
    	}
    	Runnable all = () -> Bukkit.getOnlinePlayers().forEach(p -> {
    		Chunk c = p.getLocation().getChunk();
    		if (chunks.contains(c)) task.accept(p, c);
    	});
    	if (Bukkit.isPrimaryThread()) {
    		all.run();
    	} else {
    		instance.executeSync(all);
    	}
    }

    /**
     * Keeps the chunks of a claim loaded when the server asks for it, on the thread that owns them.
     *
     * @param chunks the chunks
     */
    private void keepChunksLoaded(Collection<Chunk> chunks) {
    	if (!instance.getSettings().getBooleanSetting("keep-chunks-loaded")) return;
    	if (instance.isFolia()) {
    		chunks.forEach(c -> Bukkit.getRegionScheduler().execute(instance, c.getWorld(), c.getX(), c.getZ(), () -> c.setForceLoaded(true)));
    	} else if (Bukkit.isPrimaryThread()) {
    		chunks.forEach(c -> c.setForceLoaded(true));
    	} else {
    		instance.executeSync(() -> chunks.forEach(c -> c.setForceLoaded(true)));
    	}
    }

    /**
     * Registers the claims of a world that was not loaded when the claims were read.
     *
     * @param world the world that just loaded
     */
    public void loadPendingClaims(World world) {
    	List<PendingClaim> pending = pendingWorldClaims.remove(world.getName());
    	if (pending == null || pending.isEmpty()) return;
    	pending.forEach(p -> p.register().accept(world));
    	instance.getLogger().info("Loaded " + getNumberSeparate(String.valueOf(pending.size())) + " claims of the world '" + world.getName() + "', loaded after them.");
    }

    /**
     * The claims of an owner that wait for their world: their numbers and names stay taken meanwhile.
     *
     * @param owner the owner's UUID
     * @return the waiting claims of that owner
     */
    private List<PendingClaim> pendingClaimsOf(UUID owner) {
    	if (pendingWorldClaims.isEmpty()) return List.of();
    	List<PendingClaim> result = new ArrayList<>();
    	pendingWorldClaims.values().forEach(list -> list.forEach(p -> {
    		if (p.owner().equals(owner)) result.add(p);
    	}));
    	return result;
    }

    /**
     * Sends a message to a player.
     *
     * @param player  the player to send the message to
     * @param message the message to send
     * @param type    the type of message (ACTION_BAR, SUBTITLE, TITLE, CHAT, BOSSBAR)
     */
    public void sendMessage(Player player, String message, String type) {
    	if(message.isBlank()) {
    		return;
    	}
        switch (type) {
            case "ACTION_BAR":
                player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(message));
                return;
            case "SUBTITLE":
                player.sendTitle("", message, 0, 25, 0);
                return;
            case "TITLE":
                player.sendTitle(message, "", 0, 25, 0);
                return;
            case "CHAT":
                player.sendMessage(message);
                return;
            case "BOSSBAR":
                sendBossbarMessage(player, message);
                return;
        }
    }

    /**
     * Sends a boss bar message to a player.
     *
     * @param player  the player to send the message to
     * @param message the message to send
     */
    public void sendBossbarMessage(Player player, String message) {
        BossBar b = instance.getBossBars().checkBossBar(player);
        b.setTitle(message);
        b.setVisible(true);
        b.setColor(BarColor.RED);

        Runnable updateTask = () -> {
            if (!player.isOnline()) {
                return;
            }

            final int[] counter = {20};

            if (instance.isFolia()) {
                Runnable countdownTask = () -> {
                    if (counter[0] <= 0) {
                        b.setColor(BarColor.valueOf(instance.getSettings().getSetting("bossbar-color")));
                        b.setProgress(1);
                        // On the player's own thread: a region task at a location read earlier could find them
                        // gone to another region, where their chunk is not this thread's to read.
                        player.getScheduler().run(instance, task -> {
                        	instance.getBossBars().activeBossBar(player, player.getLocation().getChunk());
                        }, null);
                    } else {
                        counter[0]--;
                        b.setProgress(counter[0] / 20.0);
                    }
                };
                if (activeFoliaTasks.containsKey(player)) {
                    activeFoliaTasks.get(player).cancel();
                }
                ScheduledTask task = Bukkit.getAsyncScheduler().runAtFixedRate(instance, subtask -> {
                    countdownTask.run();
                    if (!player.isOnline()) {
                        subtask.cancel();
                    }
                    if (counter[0] <= 0) {
                        subtask.cancel();
                        b.setColor(BarColor.valueOf(instance.getSettings().getSetting("bossbar-color")));
                        b.setProgress(1);
                        player.getScheduler().run(instance, subsubtask -> {
                        	instance.getBossBars().activeBossBar(player, player.getLocation().getChunk());
                        }, null);
                    }
                }, 0, 100, TimeUnit.MILLISECONDS);
                activeFoliaTasks.put(player, task);
            } else {
                Runnable countdownTask = () -> {
                    if (counter[0] <= 0) {
                        b.setColor(BarColor.valueOf(instance.getSettings().getSetting("bossbar-color")));
                        b.setProgress(1);
                        instance.getBossBars().activeBossBar(player, player.getLocation().getChunk());
                    } else {
                        counter[0]--;
                        b.setProgress(counter[0] / 20.0);
                    }
                };
                if (activeTasks.containsKey(player)) {
                    activeTasks.get(player).cancel();
                }
                BukkitTask task = new BukkitRunnable() {
                    public void run() {
                        countdownTask.run();
                        if (!player.isOnline()) {
                            this.cancel();
                        }
                        if (counter[0] <= 0) {
                            this.cancel();
                            b.setColor(BarColor.valueOf(instance.getSettings().getSetting("bossbar-color")));
                            b.setProgress(1);
                            instance.getBossBars().activeBossBar(player, player.getLocation().getChunk());
                        }
                    }
                }.runTaskTimer(instance, 0L, 2L);
                activeTasks.put(player, task);
            }
        };
        updateTask.run();
    }
    
    /**
     * Returns the number separated with commas for big numbers.
     * 
     * @param text The number in string format.
     * @return The string with new format.
     */
    public String getNumberSeparate(String text) {
        if (text.contains(".")) {
            String[] parts = text.split("\\.");
            return getNumberSeparate(parts[0]) + "." + parts[1];
        }

        StringBuilder sb = new StringBuilder(text);
        int length = sb.length();

        for (int i = length - 3; i > 0; i -= 3) {
            sb.insert(i, ',');
        }

        return sb.toString();
    }
    
    /**
     * Formats a numerical string to a shortened version with appropriate suffixes (k, m, M, b, B, t, T).
     *
     * @param text The numerical string to be formatted.
     * @return The formatted string with appropriate suffix.
     */
    public String getNumberFormatted(String text) {
        // Check if the text contains a decimal point
        if (text.contains(".")) {
            String[] parts = text.split("\\.");
            // If the decimal part is ".0", ignore it
            if (parts[1].equals("0")) {
                return getNumberFormatted(parts[0]);
            } else {
                return getNumberFormatted(parts[0]) + "." + parts[1];
            }
        }

        int length = text.length();
        String mainPart;
        String decimalPart = "";

        if (length >= 4 && length <= 6) {
            mainPart = text.substring(0, length - 3);
            decimalPart = text.substring(length - 3, length - 2);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000");
        } else if (length >= 7 && length <= 9) {
            mainPart = text.substring(0, length - 6);
            decimalPart = text.substring(length - 6, length - 5);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000");
        } else if (length >= 10 && length <= 12) {
            mainPart = text.substring(0, length - 9);
            decimalPart = text.substring(length - 9, length - 8);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000000");
        } else if (length >= 13 && length <= 15) {
            mainPart = text.substring(0, length - 12);
            decimalPart = text.substring(length - 12, length - 11);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000000000");
        } else if (length >= 16 && length <= 18) {
            mainPart = text.substring(0, length - 15);
            decimalPart = text.substring(length - 15, length - 14);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000000000000");
        } else if (length >= 19 && length <= 21) {
            mainPart = text.substring(0, length - 18);
            decimalPart = text.substring(length - 18, length - 17);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000000000000000");
        } else if (length >= 22 && length <= 24) {
            mainPart = text.substring(0, length - 21);
            decimalPart = text.substring(length - 21, length - 20);
            return mainPart + (decimalPart.equals("0") ? "" : "," + decimalPart) + instance.getLanguage().getMessage("formatted-1000000000000000000000");
        } else {
            return text;
        }
    }
    
    /**
     * Gets the right syntax of the price.
     * 
     * @param price The price.
     * @return The right syntax of the given price.
     */
    public String getPrice(long price) {
    	if(instance.getSettings().getBooleanSetting("use-formatted-number")) {
    		return getNumberFormatted(String.valueOf(price));
    	} else {
    		return getNumberSeparate(String.valueOf(price));
    	}
    }
    
    /**
     * Gets the right syntax of the price.
     * 
     * @param price The price.
     * @return The right syntax of the given price.
     */
    public String getPrice(String price) {
    	if(instance.getSettings().getBooleanSetting("use-formatted-number")) {
    		return getNumberFormatted(price);
    	} else {
    		return getNumberSeparate(price);
    	}
    }

    




    /**
     * Gets a claim by chunk.
     *
     * @param chunk The chunk to get the claim for
     * @return The claim associated with the chunk, or null if none exists
     */
    public Claim getClaim(Chunk chunk) {
        return listClaims.get(chunk);
    }

    /**
     * Gets a claim by chunk coordinates, without loading the chunk (safe from any thread).
     *
     * @param worldName the world name
     * @param chunkX    the chunk X coordinate
     * @param chunkZ    the chunk Z coordinate
     * @return the claim at those coordinates, or null if none exists
     */
    public Claim getClaim(String worldName, int chunkX, int chunkZ) {
        return listClaims.getByCoords(worldName, chunkX, chunkZ);
    }
    
    /**
     * Gets a claim by its name.
     *
     * @param name The name of the target claim.
     * @param owner The owner.
     * @return The claim associated with the name, or null if none exists
     */
    public Claim getClaimByName(String name, Player owner) {
        return playerClaims.getOrDefault(owner.getUniqueId(), new CustomSet<>()).stream()
                .filter(claim -> claim.getName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }
    
    /**
     * Gets a claim by its name.
     *
     * @param name The name of the target claim.
     * @param ownerUUID The uuid of owner.
     * @return The claim associated with the name, or null if none exists
     */
    public Claim getClaimByName(String name, UUID ownerUUID) {
        return playerClaims.getOrDefault(ownerUUID, new CustomSet<>()).stream()
                .filter(claim -> claim.getName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }
    
    /**
     * Gets a protected area by its name.
     *
     * @param name The name of the target claim.
     * @return The claim associated with the name, or null if none exists
     */
    public Claim getProtectedAreaByName(String name) {
    	return playerClaims.getOrDefault(SERVER_UUID, new CustomSet<>()).stream()
    			.filter(claim -> claim.getName().equalsIgnoreCase(name))
    			.findFirst()
    			.orElse(null);
    }
    
    /**
     * Gets the set of protected areas claim object.
     * 
     * @return The set of claim of protected areas.
     */
    public CustomSet<Claim> getProtectedAreas(){
    	return playerClaims.getOrDefault(SERVER_UUID, new CustomSet<>());
    }
    
    /**
     * Gets all chunks of all claims of a player
     * 
     * @param owner The name of the owner of claims
     * @return A set of chunks
     */
    public CustomSet<Chunk> getAllChunksFromAllClaims(String owner) {
        return listClaims.entrySet()
                .stream()
                .filter(entry -> entry.getValue().getOwner().equals(owner))
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Gets all chunks of all protected areas
     * 
     * @return A set of chunks
     */
    public CustomSet<Chunk> getAllChunksFromAllProtectedAreas() {
        return listClaims.entrySet()
                .stream()
                .filter(entry -> entry.getValue().getUUID().equals(SERVER_UUID))
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Gets a set of claims in sale of a player.
     *
     * @param owner The name of the owner.
     * @return A set of claims in sale
     */
    public CustomSet<Claim> getClaimsInSale(String owner) {
        return listClaims.values()
                .stream()
                .filter(claim -> claim.getOwner().equals(owner) && claim.getSale())
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets the list of claims for the specified owner.
     *
     * @param owner The owner of the claims.
     * @return A list of claims belonging to the specified owner.
     */
    public CustomSet<Claim> getPlayerClaims(String owner) {
        return listClaims.values()
                         .stream()
                         .filter(claim -> claim.getOwner().equalsIgnoreCase(owner))
                         .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Gets the list of claims for the specified owner.
     *
     * @param targetUUID The owner's uuid of the claims.
     * @return A list of claims belonging to the specified owner.
     */
    public CustomSet<Claim> getPlayerClaims(UUID targetUUID) {
        return playerClaims.getOrDefault(targetUUID, new CustomSet<>());
    }
    
    /**
     * Whether a claim is still in use and still belongs to that player, by account. A menu or a form keeps the
     * claim it was opened on: the claim may have been sold, given, unclaimed or read again (reload) since.
     *
     * @param claim the claim
     * @param playerId the player
     * @return true if the claim is that player's own right now
     */
    public boolean isOwnedBy(Claim claim, UUID playerId) {
    	if (claim == null || playerId == null || !playerId.equals(claim.getUUID())) return false;
    	CustomSet<Claim> claims = playerClaims.get(playerId);
    	return claims != null && claims.contains(claim);
    }

    /**
     * Sets the new claims list for a UUID.
     * 
     * @param targetUUID The owner's uuid of the claims
     * @param claims The set of new claims
     */
    public void setPlayerClaims(UUID targetUUID, CustomSet<Claim> claims) {
    	playerClaims.put(targetUUID, claims);
    }

    /**
     * Gets the claim from the given chunk.
     *
     * @param chunk the chunk to get the claim from
     * @return the claim, or null if no claim exists for the chunk
     */
    public Claim getClaimFromChunk(Chunk chunk) {
        return listClaims.get(chunk);
    }
    
    /**
     * Gets the set of chunks in String format
     *
     * @param claim The target claim
     * @return the set of chunk information strings, or an empty set if no chunks are present
     */
    public CustomSet<String> getStringChunkFromClaim(Claim claim) {
        return claim.getChunks().stream()
                .map(chunk -> chunk.getWorld().getName() + ";" + chunk.getX() + ";" + chunk.getZ())
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets the number of claims a player has.
     *
     * @param targetUUID the uuid of target player
     * @return the number of claims the player has
     */
    public int getPlayerClaimsCount(UUID targetUUID) {
        return playerClaims.getOrDefault(targetUUID, new CustomSet<>()).size();
    }

    /**
     * Gets all the claim owners (excluding admin).
     *
     * @return a map of claim owners and their claim counts
     */
    public Map<String, Integer> getClaimsOwnersGui() {
    	Map<String,Integer> players = new HashMap<>();
    	playerClaims.keySet().forEach(UUID -> {
    		if(!UUID.equals(SERVER_UUID)) {
    			players.put(instance.getPlayerMain().getPlayerName(UUID), playerClaims.get(UUID).size());
    		}
    	});
        return players;
    }
    
    /**
     * Gets all the claim owners (excluding admin).
     *
     * @return a set of claim owners
     */
    public CustomSet<String> getClaimsOwners() {
        return playerClaims.values()
                .stream()
                .filter(claims -> !claims.isEmpty())
                .map(claims -> claims.iterator().next().getOwner())
                .filter(owner -> !"*".equals(owner))
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets the UUIDs of every claim owner (protected areas excluded).
     *
     * @return the owners' UUIDs
     */
    public Set<UUID> getClaimsOwnersUUID() {
        Set<UUID> owners = new HashSet<>(playerClaims.keySet());
        owners.remove(SERVER_UUID);
        return owners;
    }

    /**
     * Gets all claimed chunks.
     *
     * @return a set of all claimed chunks
     */
    public CustomSet<Chunk> getAllClaimsChunk() {
        return listClaims.keySet().stream()
                .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Gets all claims.
     *
     * @return a set of all claims
     */
    public CustomSet<Claim> getAllClaims() {
        return listClaims.values().stream()
                .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Gets the claims count (total)
     * 
     * @return an integer of the total claims count
     */
    public int getAllClaimsCount() {
    	// The claims themselves: the chunk map has one entry per chunk
    	int count = 0;
    	for (CustomSet<Claim> claims : playerClaims.values()) count += claims.size();
    	return count;
    }
    
    /**
     * Gets the claims count of protected areas
     * 
     * @return an integer of the protected areas claims count
     */
    public int getProtectedAreasCount() {
    	return playerClaims.getOrDefault(SERVER_UUID,new CustomSet<>()).size();
    }

    /**
     * Gets all members of all claims owned by the specified player.
     *
     * @param owner the owner of the claims
     * @return a set of all members of the owner's claims
     */
    public CustomSet<String> getAllMembersOfAllPlayerClaim(String owner) {
        return listClaims.values().stream()
                .filter(claim -> claim.getOwner().equals(owner))
                .flatMap(claim -> claim.getMembers().stream())
                .map(uuid -> instance.getPlayerMain().getPlayerName(uuid))
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets all online claim owners and their claim counts.
     *
     * @return a map of online claim owners and their claim counts
     */
    public Map<String, Integer> getClaimsOnlineOwners() {
        return playerClaims.values().stream()
                .flatMap(Set::stream) 
                .filter(claim -> {
                    Player player = Bukkit.getPlayerExact(claim.getOwner());
                    return player != null && player.isOnline() && !claim.getUUID().equals(SERVER_UUID);
                })
                .collect(Collectors.toConcurrentMap(
                        Claim::getOwner, 
                        claim -> 1, 
                        Integer::sum, 
                        ConcurrentHashMap::new 
                ));
    }
    
    /**
     * Gets all claim owners with claims in sale and their claim counts.
     *
     * @return a map of claim owners with claims in sale and their claim counts
     */
    public Map<String, Integer> getClaimsOwnersWithSales() {
        return playerClaims.entrySet()
                .stream()
                .filter(entry -> !entry.getKey().equals(SERVER_UUID))
                .filter(entry -> entry.getValue().stream().anyMatch(Claim::getSale))
                .collect(Collectors.toMap(
                        entry -> {
                            CustomSet<Claim> claims = entry.getValue();
                            return claims.isEmpty() ? "Unknown" : claims.iterator().next().getOwner();
                        }, 
                        entry -> (int) entry.getValue().stream().filter(Claim::getSale).count(),
                        (oldValue, newValue) -> oldValue
                ));
    }

    /**
     * Gets all offline claim owners and their claim counts.
     *
     * @return a map of offline claim owners and their claim counts
     */
    public Map<String, Integer> getClaimsOfflineOwners() {
        return playerClaims.values().stream()
                .flatMap(Set::stream)
                .filter(claim -> {
                    Player player = Bukkit.getPlayerExact(claim.getOwner());
                    return player == null && !claim.getUUID().equals(SERVER_UUID);
                })
                .collect(Collectors.toConcurrentMap(
                        Claim::getOwner,
                        claim -> 1,
                        Integer::sum,
                        ConcurrentHashMap::new
                ));
    }

    /**
     * Gets the claims where the specified player is a member but not the owner.
     *
     * @param player the player
     * @return a set of claims where the player is a member but not the owner
     */
    public CustomSet<Claim> getClaimsWhereMemberNotOwner(Player player) {
    	UUID playerId = player.getUniqueId();
    	String playerName = player.getName();
        return listClaims.entrySet().stream()
                .filter(entry -> !playerId.equals(entry.getValue().getUUID()) && entry.getValue().getMembers().contains(playerId))
                .map(Map.Entry::getValue)
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets the names of all claims owned by the specified owner.
     *
     * @param owner the owner of the claims
     * @return a set of claim names owned by the owner
     */
    public CustomSet<String> getClaimsNameFromOwner(String owner) {
        return listClaims.entrySet().stream()
                .filter(entry -> entry.getValue().getOwner().equalsIgnoreCase(owner))
                .map(entry -> entry.getValue().getName())
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets the names of all claims in sale owned by the specified owner.
     *
     * @param owner the owner of the claims
     * @return a set of claim names in sale owned by the owner
     */
    public CustomSet<String> getClaimsNameInSaleFromOwner(String owner) {
        return listClaims.entrySet().stream()
                .filter(entry -> entry.getValue().getOwner().equalsIgnoreCase(owner) && entry.getValue().getSale())
                .map(entry -> entry.getValue().getName())
                .collect(Collectors.toCollection(CustomSet::new));
    }

    /**
     * Gets all members in claim chat mode for the specified player.
     *
     * @param playerName the name of the player
     * @return a list of all members in claim chat mode for the player
     */
    public List<String> getAllMembersWithPlayerParallel(String playerName) {
        return listClaims.values().stream()
                .filter(claim -> claim.getMembers().contains(instance.getPlayerMain().getPlayerUUID(playerName)))
                .flatMap(claim -> claim.getMembers().stream())
                .map(uuid -> instance.getPlayerMain().getPlayerName(uuid))
                .filter(member -> !member.equals(playerName))
                .distinct()
                .collect(Collectors.toList());
    }
    
    /**
     * Converts a set of UUIDs to a set of player names using instance.getPlayerMain().getPlayerName(UUID).
     *
     * @param uuids The set of UUIDs to be converted.
     * @return A set of player names.
     */
    public CustomSet<String> convertUUIDSetToStringSet(Set<UUID> uuids) {
        return uuids.stream()
                .map(uuid -> instance.getPlayerMain().getPlayerName(uuid))
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(CustomSet::new));
    }
    
    /**
     * Checks if all chunks in the set are from the same world.
     *
     * @param chunks The set of chunks to check.
     * @return true if all chunks are from the same world, false otherwise.
     */
    public boolean areChunksInSameWorld(Set<Chunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return true; // Or false depending on the desired logic for null or empty sets
        }

        World firstWorld = null;
        for (Chunk chunk : chunks) {
            if (firstWorld == null) {
                firstWorld = chunk.getWorld();
            } else if (!chunk.getWorld().equals(firstWorld)) {
                return false;
            }
        }

        return true;
    }
    
    /**
     * Checks if at least one chunk in the given set is adjacent to the specified chunk.
     *
     * @param chunks The set of chunks to check.
     * @param targetChunk The chunk to check adjacency against.
     * @return true if at least one chunk is adjacent to the target chunk, false otherwise.
     */
    public boolean isAnyChunkAdjacent(Set<Chunk> chunks, Chunk targetChunk) {
        int targetX = targetChunk.getX();
        int targetZ = targetChunk.getZ();
        World targetWorld = targetChunk.getWorld();

        for (Chunk chunk : chunks) {
            if (!chunk.getWorld().equals(targetWorld)) {
                continue; // Skip chunks from different worlds
            }
            int x = chunk.getX();
            int z = chunk.getZ();

            // Check adjacency (4 directions)
            if ((x == targetX + 1 && z == targetZ) || 
                (x == targetX - 1 && z == targetZ) || 
                (x == targetX && z == targetZ + 1) || 
                (x == targetX && z == targetZ - 1)) {
                return true;
            }
        }

        return false;
    }
    
    /**
     * Checks if all chunks in a set are adjacent (connected).
     * 
     * @param chunks The set of chunks to check.
     * @return true if all chunks are connected, false otherwise.
     */
    public boolean areChunksConnected(Set<Chunk> chunks) {
        if (chunks.size() < 2) return true; // 0 or 1 chunk => always connected

        // Create a mutable set to track unvisited chunks
        Set<Chunk> remainingChunks = new HashSet<>(chunks);
        Queue<Chunk> queue = new ArrayDeque<>();
        Chunk start = remainingChunks.iterator().next();
        
        queue.add(start);
        remainingChunks.remove(start);

        // Perform BFS (Breadth-First Search) to check adjacency
        while (!queue.isEmpty()) {
            Chunk current = queue.poll();
            int x = current.getX(), z = current.getZ();

            // Check and add adjacent chunks
            remainingChunks.removeIf(chunk -> {
                if ((chunk.getX() == x + 1 && chunk.getZ() == z) ||
                    (chunk.getX() == x - 1 && chunk.getZ() == z) ||
                    (chunk.getX() == x && chunk.getZ() == z + 1) ||
                    (chunk.getX() == x && chunk.getZ() == z - 1)) {
                    queue.add(chunk);
                    return true;
                }
                return false;
            });

            // Stop early if all chunks are visited
            if (remainingChunks.isEmpty()) return true;
        }

        return false;
    }

    /**
     * Checks if at least one chunk in the first set is adjacent to any chunk in the second set.
     *
     * @param set1 The first set of chunks.
     * @param set2 The second set of chunks.
     * @return true if at least one chunk from set1 is adjacent to any chunk in set2, false otherwise.
     */
    public boolean isAnyChunkAdjacentBetweenSets(Set<Chunk> set1, CustomSet<Chunk> set2) {
        for (Chunk chunk1 : set1) {
            int x1 = chunk1.getX();
            int z1 = chunk1.getZ();
            World world1 = chunk1.getWorld();

            for (Chunk chunk2 : set2) {
                if (!chunk2.getWorld().equals(world1)) {
                    continue; // Skip chunks from different worlds
                }
                int x2 = chunk2.getX();
                int z2 = chunk2.getZ();

                // Check adjacency (4 directions)
                if ((x1 == x2 + 1 && z1 == z2) || 
                    (x1 == x2 - 1 && z1 == z2) || 
                    (x1 == x2 && z1 == z2 + 1) || 
                    (x1 == x2 && z1 == z2 - 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Teleports the player to the specified location.
     *
     * @param player the player to teleport
     * @param loc    the location to teleport to
     */
    public void goClaim(Player player, Location loc) {
        if (loc == null) return;

        CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
        int delay = cPlayer.getDelay();

        if (instance.getPlayerMain().checkPermPlayer(player, "scs.bypass") || delay == 0) {
            teleportPlayer(player, loc);
            player.sendMessage(instance.getLanguage().getMessage("teleportation-success"));
            return;
        }

        player.sendMessage(instance.getLanguage().getMessage("teleportation-in-progress").replace("%delay%", String.valueOf(delay)));
        Location originalLocation = player.getLocation().clone();
        playerLocations.put(player, originalLocation);

        Runnable teleportTask = createTeleportTask(player, loc, originalLocation, delay);
        if (instance.isFolia()) {
            Bukkit.getAsyncScheduler().runAtFixedRate(instance, task -> {
                teleportTask.run();
                if (!playerLocations.containsKey(player)) task.cancel();
            }, 0, 500, TimeUnit.MILLISECONDS);
        } else {
            new BukkitRunnable() {
                public void run() {
                    teleportTask.run();
                    if (!playerLocations.containsKey(player)) this.cancel();
                }
            }.runTaskTimer(instance, 0L, 10L);
        }
    }

    /**
     * Teleports the player.
     *
     * @param player the player to teleport
     * @param loc    the location to teleport to
     */
    public void teleportPlayer(Player player, Location loc) {
        if (instance.isFolia()) {
        	Location playerLoc = player.getLocation();
        	if (player.isOnline() && !player.isDead()) {
                player.teleportAsync(loc).thenAccept(success -> {
                	if (success) {
                		checkAndRemoveFly(player, loc);
                	}
                	instance.executeSync(() -> {
    		    		PlayerTeleportEvent e = new PlayerTeleportEvent(player, playerLoc, loc);
    		    		Bukkit.getPluginManager().callEvent(e);
                	});
                });
        	}
        } else if (player.isOnline() && !player.isDead()) {
            player.teleport(loc);
            checkAndRemoveFly(player, loc);
        }
    }

    /**
     * Checks if the player should lose fly after teleporting.
     * Removes fly if the destination chunk is not in a claim with fly enabled.
     *
     * @param player The player to check.
     * @param loc    The destination location.
     */
    private void checkAndRemoveFly(Player player, Location loc) {
        Chunk destChunk = loc.getChunk();
        Claim destClaim = getClaim(destChunk);
        if (destClaim == null || !destClaim.getPermissionForPlayer("Fly", player)) {
            instance.getPlayerMain().removePlayerFly(player);
        }
    }
    
    /**
     * Teleports the player to expulsion location.
     * 
     * @param player The player to teleport.
     */
    public void teleportPlayerToExpulsion(Player player) {
    	Location loc = instance.getSettings().getExpulsionLocation();
    	teleportPlayer(player,loc == null ? Bukkit.getWorlds().get(0).getSpawnLocation() : loc);
    }
    
    /**
     * Creates the teleport task for goClaim method.
     *
     * @param player           the player to teleport
     * @param loc              the location to teleport to
     * @param originalLocation the original location of the player
     * @param delay            the delay for teleportation
     * @return the teleport task
     */
    private Runnable createTeleportTask(Player player, Location loc, Location originalLocation, int delay) {
        return new Runnable() {
            int countdown = delay * 2;

            @Override
            public void run() {
                if (!player.isOnline() || !playerLocations.containsKey(player)) {
                    playerLocations.remove(player);
                    return;
                }

                if (!instance.getSettings().getBooleanSetting("teleportation-delay-moving")) {
                    Location currentLocation = player.getLocation();
                    if (!currentLocation.equals(originalLocation) && 
                            (currentLocation.getX() != originalLocation.getX() || 
                             currentLocation.getY() != originalLocation.getY() || 
                             currentLocation.getZ() != originalLocation.getZ())) {
                        player.sendMessage(instance.getLanguage().getMessage("teleportation-canceled-moving"));
                        playerLocations.remove(player);
                        return;
                    }
                }

                if (countdown <= 0) {
                    teleportPlayer(player, loc);
                    player.sendMessage(instance.getLanguage().getMessage("teleportation-success"));
                    playerLocations.remove(player);
                } else {
                    countdown--;
                }
            }
        };
    }

    /**
     * Checks if the given claim name is already used.
     *
     * @param ownerId the owner's uuid of the claim
     * @param name  the name of the claim
     * @return true if the name is already used, false otherwise
     */
    public boolean checkName(UUID ownerId, String name) {
        return playerClaims.getOrDefault(ownerId, new CustomSet<>()).stream()
                .noneMatch(claim -> claim.getName().toLowerCase().equals(name.toLowerCase()))
                // A claim waiting for its world keeps its name: rows are found by owner and name.
                && pendingClaimsOf(ownerId).stream().noneMatch(p -> p.name().equalsIgnoreCase(name));
    }

    /**
     * Gets the claim name by the chunk.
     *
     * @param chunk the chunk to get the name from
     * @return the claim name
     */
    public String getClaimNameByChunk(Chunk chunk) {
        Claim claim = listClaims.getOrDefault(chunk, null);
        return claim == null ? "" : claim.getName();
    }

    /**
     * Gets the claim coordinates as a string by the claim.
     *
     * @param claim the claim to get the coordinates from
     * @return the claim coordinates as a string
     */
    public String getClaimCoords(Claim claim) {
        Location loc = claim.getLocation();
        String world = instance.getSettings().getWorldAliase(loc.getWorld().getName());
        String x = String.valueOf(Math.round(loc.getX() * 10.0 / 10.0));
        String y = String.valueOf(Math.round(loc.getY() * 10.0 / 10.0));
        String z = String.valueOf(Math.round(loc.getZ() * 10.0 / 10.0));
        return world + ", " + x + ", " + y + ", " + z;
    }
    
    /**
     * Finds a free ID for a new claim.
     *
     * @param targetUUID The target player uuid
     * @return the next available ID
     */
    public int findFreeId(UUID targetUUID) {
        int max = playerClaims.getOrDefault(targetUUID, new CustomSet<>())
                .stream()
                .mapToInt(Claim::getId)
                .max()
                .orElse(-1);
        // A claim waiting for its world keeps its number (and its name "claim-<number>").
        for (PendingClaim p : pendingClaimsOf(targetUUID)) {
        	max = Math.max(max, p.id());
        }
        return max + 1;
    }

    /**
     * Finds a free ID for a new protected area.
     *
     * @return the next available ID
     */
    public int findFreeIdProtectedArea() {
        return findFreeId(SERVER_UUID);
    }
    
    /**
     * Gets the location of the center of the chunk with the Y-coordinate at the maximum height.
     *
     * @param chunk The chunk for which the center location is to be calculated.
     * @return The location at the center of the chunk with the Y-coordinate at the maximum height.
     */
    public Location getCenterLocationOfChunk(Chunk chunk) {
        World world = chunk.getWorld();
        int centerX = (chunk.getX() << 4) + 8;
        int centerZ = (chunk.getZ() << 4) + 8;
        int maxY = world.getHighestBlockYAt(centerX, centerZ);
        return new Location(world, centerX, maxY, centerZ);
    }

    /**
     * Computes a chunk's center location (highest block Y) on the chunk's region thread,
     * blocking the calling thread until done. Must be called from an async thread (never a
     * region or main thread) to avoid deadlock.
     *
     * @param chunk the chunk
     * @return the center location, or the chunk center at y=0 if it could not be computed
     */
    private Location getCenterLocationOfChunkSync(Chunk chunk) {
        CompletableFuture<Location> future = new CompletableFuture<>();
        Location regionLoc = new Location(chunk.getWorld(), (chunk.getX() << 4) + 8, 0, (chunk.getZ() << 4) + 8);
        instance.executeAsyncLocation(() -> future.complete(getCenterLocationOfChunk(chunk)), regionLoc);
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            return regionLoc;
        }
    }

    /**
     * Packs chunk coordinates into a single long key.
     *
     * @param cx the chunk X coordinate
     * @param cz the chunk Z coordinate
     * @return the packed key
     */
    private static long chunkKey(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
    }

    /**
     * Groups particle locations by the chunk that owns them.
     *
     * @param locations the particle locations
     * @return a map of packed chunk key to the locations within that chunk
     */
    private Map<Long, List<Location>> groupLocationsByChunk(Set<Location> locations) {
        Map<Long, List<Location>> byChunk = new HashMap<>();
        for (Location loc : locations) {
            byChunk.computeIfAbsent(chunkKey(loc.getBlockX() >> 4, loc.getBlockZ() >> 4), k -> new ArrayList<>()).add(loc);
        }
        return byChunk;
    }

    /**
     * Spawns particle locations on Folia, dispatching each group to its chunk's region thread.
     *
     * @param world       the world
     * @param byChunk     the particle locations grouped by chunk key
     * @param dustOptions the dust options
     */
    private void spawnParticlesByRegion(World world, Map<Long, List<Location>> byChunk, Particle.DustOptions dustOptions) {
        byChunk.forEach((key, locs) -> {
            int cx = (int) (key >> 32);
            int cz = key.intValue();
            Bukkit.getRegionScheduler().execute(instance, world, cx, cz, () -> {
                for (Location loc : locs) {
                    world.spawnParticle(Compat.DUST, loc, 1, 0, 0, 0, 0, dustOptions);
                }
            });
        });
    }
    
    /**
     * Replaces the character at the specified index in the given string with the specified new character.
     *
     * @param str the original string
     * @param index the index of the character to be replaced
     * @param newChar the new character to replace the old character
     * @return a new string with the character at the specified index replaced by the new character, 
     *         or {@code null} if the input string is {@code null}
     * @throws IllegalArgumentException if the index is out of bounds (less than 0 or greater than or equal to the length of the string)
     */
    public static String replaceCharAt(String str, int index, char newChar) {
        if (str == null) {
            return null;
        }
        if (index < 0 || index >= str.length()) {
            throw new IllegalArgumentException("Index out of bounds");
        }
        StringBuilder sb = new StringBuilder(str);
        sb.setCharAt(index, newChar);
        return sb.toString();
    }

    /**
     * Removes the character at the specified index in the given string.
     *
     * @param str the original string
     * @param index the index of the character to be removed
     * @return a new string with the character at the specified index removed, 
     *         or {@code null} if the input string is {@code null}
     * @throws IllegalArgumentException if the index is out of bounds (less than 0 or greater than or equal to the length of the string)
     */
    public static String removeCharAt(String str, int index) {
        if (str == null) {
            return null;
        }
        if (index < 0 || index >= str.length()) {
            throw new IllegalArgumentException("Index out of bounds");
        }
        StringBuilder sb = new StringBuilder(str);
        sb.deleteCharAt(index);
        return sb.toString();
    }
    
    /**
     * Removes characters from the given string at the specified indices.
     *
     * @param str the original string
     * @param indices the list of indices of characters to be removed
     * @return a new string with the characters at the specified indices removed
     */
    public static String removeCharsAtIndices(String str, List<Integer> indices) {
        if (str == null) {
            return null;
        }

        // Sort indices in descending order
        Collections.sort(indices, Collections.reverseOrder());

        StringBuilder sb = new StringBuilder(str);
        for (int index : indices) {
            if (index < 0 || index >= sb.length()) {
                throw new IllegalArgumentException("Index out of bounds: " + index);
            }
            sb.deleteCharAt(index);
        }

        return sb.toString();
    }
    
    /**
     * Class for converting claim
     */
    private static class ClaimData {
        int id;
        String owner_uuid;
        String owner_name;
        String claim_name;
        String claim_description;
        String chunks;
        String world_name;
        String location;
        String members;
        String permissions;
        boolean for_sale;
        double sale_price;
        String bans;

        public ClaimData(int id, String owner_uuid, String owner_name, String claim_name, String claim_description, String chunks, String world_name, String location, String members, String permissions, boolean for_sale, double sale_price, String bans) {
            this.id = id;
            this.owner_uuid = owner_uuid;
            this.owner_name = owner_name;
            this.claim_name = claim_name;
            this.claim_description = claim_description;
            this.chunks = chunks;
            this.world_name = world_name;
            this.location = location;
            this.members = members;
            this.permissions = permissions;
            this.for_sale = for_sale;
            this.sale_price = sale_price;
            this.bans = bans;
        }
    }
    
    /**
     * Converts old local to new local
     */
    public void convertLocalToNewLocal() {
    	
    	StringBuilder natural = new StringBuilder();
    	StringBuilder visitors = new StringBuilder();
    	StringBuilder members_ = new StringBuilder();

        for (String key : instance.getSettings().getDefaultValues().get("natural").keySet()) {
            if (instance.getSettings().getDefaultValues().get("natural").get(key)) {
                natural.append("1");
                continue;
            }
            natural.append("0");
        }
        
        for (String key : instance.getSettings().getDefaultValues().get("visitors").keySet()) {
            if (instance.getSettings().getDefaultValues().get("visitors").get(key)) {
                visitors.append("1");
                continue;
            }
            visitors.append("0");
        }
        
        for (String key : instance.getSettings().getDefaultValues().get("members").keySet()) {
            if (instance.getSettings().getDefaultValues().get("members").get(key)) {
                members_.append("1");
                continue;
            }
            members_.append("0");
        }
        
        instance.getSettings().setDefaultValuesCode(natural.toString(),"natural");
        instance.getSettings().setDefaultValuesCode(visitors.toString(),"visitors");
        instance.getSettings().setDefaultValuesCode(members_.toString(),"members");
    	
    	instance.info("Starting the conversion.");
        HikariConfig localConfig = new HikariConfig();
        localConfig.setJdbcUrl("jdbc:sqlite:" + new File(instance.getDataFolder(), "claims.db").getAbsolutePath());
        localConfig.addDataSourceProperty("busy_timeout", "5000"); // Set busy timeout to 5 seconds

        int[] count = {0};

        try (HikariDataSource localDataSource = new HikariDataSource(localConfig);
             Connection connection = localDataSource.getConnection()) {

            String getQuery = "SELECT * FROM scs_claims";
            try (PreparedStatement preparedStatement = connection.prepareStatement(getQuery);
                 ResultSet rs = preparedStatement.executeQuery()) {

                List<CompletableFuture<ClaimData>> futureClaims = new ArrayList<>();

                while (rs.next()) {
                    int id = rs.getInt("id");
                    String uuid = rs.getString("uuid");
                    String owner_uuid = uuid.equals("aucun") ? SERVER_UUID.toString() : uuid;
                    String owner_name = rs.getString("name").equals("admin") ? "*" : rs.getString("name");
                    String claim_name = rs.getString("claim_name");
                    String claim_description = rs.getString("claim_description");
                    String world_name = rs.getString("World");
                    World check_world = Bukkit.getWorld(world_name);
                    World world = check_world == null ? Bukkit.createWorld(new WorldCreator(world_name)) : check_world;
                    if (world == null) continue;
                    String location = rs.getString("Location");
                    String members = rs.getString("Members");
                    String permissions = instance.getSettings().getDefaultValuesCode("all");
                    
                    boolean for_sale = rs.getBoolean("isSale");
                    double sale_price = rs.getDouble("SalePrice");
                    String bans = rs.getString("Bans");
                    Set<Chunk> chunks = ConcurrentHashMap.newKeySet();

                    List<Integer> X = Arrays.stream(rs.getString("X").split(";"))
                            .map(String::trim)
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                    List<Integer> Z = Arrays.stream(rs.getString("Z").split(";"))
                            .map(String::trim)
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                    if (X.size() != Z.size()) continue;

                    if (instance.isFolia()) {
                        List<CompletableFuture<Void>> futures = new ArrayList<>();
                        for (int i = 0; i < X.size(); i++) {
                            int x = X.get(i);
                            int z = Z.get(i);
                            CompletableFuture<Void> future = world.getChunkAtAsync(x, z).thenAccept(chunks::add).exceptionally(ex -> {
                                instance.getLogger().severe("Failed to load chunk asynchronously during conversion: " + ex.getMessage());
                                ex.printStackTrace();
                                return null;
                            });
                            futures.add(future);
                        }

                        CompletableFuture<ClaimData> claimFuture = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                                .thenApply(v -> {
                                    count[0]++;
                                    return new ClaimData(id, owner_uuid, owner_name, claim_name, claim_description, serializeChunks(chunks), world_name, location, members, permissions, for_sale, sale_price, bans);
                                });
                        futureClaims.add(claimFuture);
                    } else {
                        for (int i = 0; i < X.size(); i++) {
                            int x = X.get(i);
                            int z = Z.get(i);
                            Chunk chunk = world.getChunkAt(x, z);
                            chunks.add(chunk);
                        }
                        count[0]++;
                        ClaimData claimData = new ClaimData(id, owner_uuid, owner_name, claim_name, claim_description, serializeChunks(chunks), world_name, location, members, permissions, for_sale, sale_price, bans);
                        futureClaims.add(CompletableFuture.completedFuture(claimData));
                    }
                }

                // Wait for all async operations to complete
                CompletableFuture<Void> allClaimsFuture = CompletableFuture.allOf(futureClaims.toArray(new CompletableFuture[0]));
                allClaimsFuture.thenRun(() -> {
                    try (Connection targetConnection = instance.getDataSource().getConnection();
                         PreparedStatement stmt = targetConnection.prepareStatement("INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, for_sale, sale_price, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {

                        for (CompletableFuture<ClaimData> future : futureClaims) {
                            ClaimData claimData;
                            try {
                                claimData = future.get();
                            } catch (Exception e) {
                                instance.getLogger().severe("Failed to get claim data from future: " + e.getMessage());
                                e.printStackTrace();
                                continue;
                            }
                            stmt.setInt(1, claimData.id);
                            stmt.setString(2, claimData.owner_uuid);
                            stmt.setString(3, claimData.owner_name);
                            stmt.setString(4, claimData.claim_name);
                            stmt.setString(5, claimData.claim_description);
                            stmt.setString(6, claimData.chunks);
                            stmt.setString(7, claimData.world_name);
                            stmt.setString(8, claimData.location);
                            stmt.setString(9, claimData.members);
                            stmt.setString(10, claimData.permissions);
                            stmt.setBoolean(11, claimData.for_sale);
                            stmt.setDouble(12, claimData.sale_price);
                            stmt.setString(13, claimData.bans);
                            stmt.addBatch();
                        }

                        stmt.executeBatch();
                    } catch (SQLException e) {
                        instance.getLogger().severe("Failed to batch insert converted claims: " + e.getMessage());
                        e.printStackTrace();
                    }

                    // Send logs
                    instance.info(net.md_5.bungee.api.ChatColor.DARK_GREEN + getNumberSeparate(String.valueOf(count[0])) + " claims converted.");

                }).exceptionally(ex -> {
                    instance.getLogger().severe("Failed to complete old-to-new conversion: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                }).join(); // Ensure all async operations complete before finishing
                
                Runnable task = () -> {
                	if (localDataSource != null) {
                        localDataSource.close();
                    }

                    // Delete the database file
                    File dbFile = new File(instance.getDataFolder(), "claims.db");
                    if (dbFile.exists()) {
                        boolean isDeleted = dbFile.delete();
                        if (isDeleted) {
                            instance.getLogger().info("Old database file deleted successfully.");
                        }
                    }
                };
                
                if(instance.isFolia()) {
                	Bukkit.getAsyncScheduler().runDelayed(instance, t -> task.run(), 10, TimeUnit.SECONDS);
                } else {
                    Bukkit.getScheduler().runTaskLater(instance, new Runnable() {
                        @Override
                        public void run() {
                        	task.run();
                        }
                    }, 200L); // 20 ticks = 1 seconde, donc 200 ticks = 10 secondes
                }

            }
        } catch (SQLException e) {
            instance.getLogger().severe("Failed to convert old claims to new format: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Converts old distant to new distant
     */
    public void convertDistantToNewDistant() {
    	
    	StringBuilder natural = new StringBuilder();
    	StringBuilder visitors = new StringBuilder();
    	StringBuilder members_ = new StringBuilder();

        for (String key : instance.getSettings().getDefaultValues().get("natural").keySet()) {
            if (instance.getSettings().getDefaultValues().get("natural").get(key)) {
                natural.append("1");
                continue;
            }
            natural.append("0");
        }
        
        for (String key : instance.getSettings().getDefaultValues().get("visitors").keySet()) {
            if (instance.getSettings().getDefaultValues().get("visitors").get(key)) {
                visitors.append("1");
                continue;
            }
            visitors.append("0");
        }
        
        for (String key : instance.getSettings().getDefaultValues().get("members").keySet()) {
            if (instance.getSettings().getDefaultValues().get("members").get(key)) {
                members_.append("1");
                continue;
            }
            members_.append("0");
        }
        
        instance.getSettings().setDefaultValuesCode(natural.toString(),"natural");
        instance.getSettings().setDefaultValuesCode(visitors.toString(),"visitors");
        instance.getSettings().setDefaultValuesCode(members_.toString(),"members");
    	
    	int count = 0;
        try (Connection connection = instance.getDataSource().getConnection()) {
            String getQuery = "SELECT * FROM scs_claims";
            try (PreparedStatement preparedStatement = connection.prepareStatement(getQuery)) {
                try (ResultSet rs = preparedStatement.executeQuery()) {
                    while (rs.next()) {
        	   
                    	int id = rs.getInt("id");
		        	    String owner_name = rs.getString("name");
		        	    String owner_uuid = owner_name.equals("*") ? SERVER_UUID.toString() : rs.getString("uuid");
		        	    String claim_name = rs.getString("claim_name");
		        	    String claim_description = rs.getString("claim_description");
		        	    String world_name = rs.getString("World");
                        World check_world = Bukkit.getWorld(world_name);
                        World world = check_world == null ? Bukkit.createWorld(new WorldCreator(world_name)) : check_world;
                        if(world == null) continue;
		        	    String location = rs.getString("Location");
		        	    String members = rs.getString("Members");
		        	    String permissions = instance.getSettings().getDefaultValuesCode("all");
		        	    boolean for_sale = rs.getBoolean("isSale");
		        	    Double sale_price = rs.getDouble("SalePrice");
		        	    String bans = rs.getString("Bans");
		        	    Set<Chunk> chunks = ConcurrentHashMap.newKeySet();
		        	   
		                List<Integer> X = Arrays.stream(rs.getString("X").split(";"))
		                		.map(String::trim)
		                        .map(Integer::parseInt)
		                        .collect(Collectors.toList());
		                List<Integer> Z = Arrays.stream(rs.getString("Z").split(";"))
		                        .map(String::trim)
		                        .map(Integer::parseInt)
		                        .collect(Collectors.toList());
		                if(X.size() != Z.size()) continue;
		               
		                Iterator<Integer> xIterator = X.iterator();
		                Iterator<Integer> zIterator = Z.iterator();
		               
		                count++;
		               
		                Runnable task = () -> {
		            	    instance.executeAsync(() -> {
		                        try (PreparedStatement stmt = connection.prepareStatement("INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, for_sale, sale_price, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
								    stmt.setInt(1, id);
								    stmt.setString(2, owner_uuid);
								    stmt.setString(3, owner_name);
								    stmt.setString(4, claim_name);
								    stmt.setString(5, claim_description);
								    stmt.setString(6, serializeChunks(chunks));
								    stmt.setString(7, world_name);
								    stmt.setString(8, location);
								    stmt.setString(9, members);
							 	    stmt.setString(10, permissions);
							 	    stmt.setBoolean(11, for_sale);
								    stmt.setDouble(12, sale_price);
								    stmt.setString(13, bans);
								    stmt.executeUpdate();
		                        } catch (SQLException e) {
		                    	    instance.getLogger().severe("Failed to insert converted distant claim: " + e.getMessage());
		                    	    e.printStackTrace();
		                        }
		            	    });
		                };
		               
		                if (instance.isFolia()) {
                            List<CompletableFuture<Void>> futures = new ArrayList<>();

                            while (xIterator.hasNext() && zIterator.hasNext()) {
                                int x = xIterator.next();
                                int z = zIterator.next();
                                CompletableFuture<Void> future = world.getChunkAtAsync(x, z).thenAccept(chunk -> {
                                    chunks.add(chunk);
                                }).exceptionally(ex -> {
                                    instance.getLogger().severe("Failed to load chunk asynchronously during distant conversion: " + ex.getMessage());
                                    ex.printStackTrace();
                                    return null;
                                });
                                futures.add(future);
                            }

                            CompletableFuture<Void> allOf = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
                            allOf.thenRun(() -> {
                                task.run();
                            }).exceptionally(ex -> {
                                instance.getLogger().severe("Failed to complete distant conversion task: " + ex.getMessage());
                                ex.printStackTrace();
                                return null;
                            });
                        } else {
                            while (xIterator.hasNext() && zIterator.hasNext()) {
                                int x = xIterator.next();
                                int z = zIterator.next();
                                Chunk chunk = world.getChunkAt(x, z);
                                chunks.add(chunk);
                            }
                            task.run();
                        }

                    }
                }
            }
            instance.getLogger().info(getNumberSeparate(String.valueOf(count)) + " claims converted.");
        } catch (SQLException e) {
            instance.getLogger().severe("Failed to convert distant claims to new format: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Imports the claims from XClaims
     */
    public void importFromXClaims(CommandSender sender) {
    	instance.executeAsync(() -> {
    		File file = new File(instance.getDataFolder(), "xclaims.yml");
    		int imported = 0;
    		int skipped = 0;
    		FileConfiguration config = YamlConfiguration.loadConfiguration(file);
    		Map<UUID, Integer> nextId = new HashMap<>();
    		Set<String> taken = new HashSet<>();
    		// Chunks named by their coordinates (none is loaded, they used to be, off the server thread on Paper),
    		// every claim written in one transaction, and the count said once it is all written.
    		try (Connection connection = instance.getDataSource().getConnection()) {
    			connection.setAutoCommit(false);
    			try (PreparedStatement stmt = connection.prepareStatement(
    					"INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
    				for (String key : config.getKeys(false)) {
    					try {
    						String claim_name = config.getString(key + ".name").replace(" ", "_");
    						String owner = config.getString(key + ".owner");
    						UUID uuid_owner = UUID.fromString(owner);
    						String owner_name = Bukkit.getOfflinePlayer(uuid_owner).getName();
    						String world_name = config.getString(key + ".world");
    						World world = world_name == null ? null : Bukkit.getWorld(world_name);
    						ConfigurationSection chunkSection = config.getConfigurationSection(key + ".chunks");
    						if (world == null || chunkSection == null) { skipped++; continue; }
    						Set<Chunk> chunks = new CustomSet<>();
    						Set<String> keys = new HashSet<>();
    						boolean free = true;
    						for (String chunkId : chunkSection.getKeys(false)) {
    							int x = chunkSection.getInt(chunkId + ".x");
    							int z = chunkSection.getInt(chunkId + ".z");
    							Chunk chunk = chunkAt(world, x, z);
    							String k = world_name + ";" + x + ";" + z;
    							if (listClaims.containsKey(chunk) || taken.contains(k)) free = false;
    							chunks.add(chunk);
    							keys.add(k);
    						}
    						if (!free || chunks.isEmpty()) { skipped++; continue; }
    						taken.addAll(keys);
    						ConfigurationSection userSection = config.getConfigurationSection(key + ".users");
    						Set<String> list_users = new HashSet<>(userSection == null ? Set.of() : userSection.getKeys(false));
    						if (owner_name != null) list_users.add(owner_name);
    						int id = nextId.computeIfAbsent(uuid_owner, this::findFreeId);
    						nextId.put(uuid_owner, id + 1);
    						Location loc = getCenterLocationOfChunkSync(chunks.iterator().next());
    						stmt.setInt(1, id);
    						stmt.setString(2, owner);
    						stmt.setString(3, owner_name == null ? owner : owner_name);
    						stmt.setString(4, claim_name);
    						stmt.setString(5, instance.getLanguage().getMessage("default-description"));
    						stmt.setString(6, serializeChunks(chunks));
    						stmt.setString(7, world_name);
    						stmt.setString(8, getLocationString(loc));
    						stmt.setString(9, String.join(";", list_users));
    						stmt.setString(10, instance.getSettings().getDefaultValuesCode("all"));
    						stmt.setString(11, "");
    						stmt.addBatch();
    						imported++;
    					} catch (RuntimeException e) {
    						instance.getLogger().warning("XClaims import: the claim " + key + " could not be read, skipped: " + e);
    						skipped++;
    					}
    				}
    				if (imported > 0) stmt.executeBatch();
    				connection.commit();
    			} catch (SQLException e) {
    				connection.rollback();
    				throw e;
    			} finally {
    				connection.setAutoCommit(true);
    			}
    		} catch (SQLException e) {
    			instance.getLogger().severe("Failed to import the claims of XClaims, nothing was imported: " + e.getMessage());
    			e.printStackTrace();
    			instance.executeSync(() -> sender.sendMessage(instance.getLanguage().getMessage("error")));
    			return;
    		}
    		int done = imported;
    		instance.getLogger().info("XClaims import: " + done + " claims imported, " + skipped + " skipped (chunks already claimed, world not loaded or unreadable).");
    		instance.executeSync(() -> {
    			sender.sendMessage(getNumberSeparate(String.valueOf(done))+" imported claims, reloading..");
    			Bukkit.dispatchCommand(sender, "scs reload");
    		});
    	});
    }
    
    /**
     * Imports the claims from GriefPrevention
     */
    public void importFromGriefPrevention(CommandSender sender) {
    	// 1. GriefPrevention's claims read on the server thread: its data store is not made for other threads. Only
    	// coordinates are taken, no chunk is loaded.
    	record GpClaim(UUID owner, String ownerName, String world, List<int[]> chunks, Set<UUID> trusted) {}
    	instance.executeSync(() -> {
    		List<GpClaim> found = new ArrayList<>();
    		for (me.ryanhamshire.GriefPrevention.Claim claim : GriefPrevention.instance.dataStore.getClaims()) {
    			UUID owner = claim.getOwnerID();
    			Location lesser = claim.getLesserBoundaryCorner();
    			Location greater = claim.getGreaterBoundaryCorner();
    			if (owner == null || lesser == null || greater == null || lesser.getWorld() == null) continue;
    			if (greater.getWorld() != null && !greater.getWorld().equals(lesser.getWorld())) continue;
    			List<int[]> chunks = new ArrayList<>();
    			for (int x = Math.min(lesser.getBlockX(), greater.getBlockX()) >> 4; x <= Math.max(lesser.getBlockX(), greater.getBlockX()) >> 4; x++) {
    				for (int z = Math.min(lesser.getBlockZ(), greater.getBlockZ()) >> 4; z <= Math.max(lesser.getBlockZ(), greater.getBlockZ()) >> 4; z++) {
    					chunks.add(new int[] { x, z });
    				}
    			}
    			// Build and manager trust become members (they used to be lost: only the owner was kept)
    			ArrayList<String> builders = new ArrayList<>(), containers = new ArrayList<>(), accessors = new ArrayList<>(), managers = new ArrayList<>();
    			claim.getPermissions(builders, containers, accessors, managers);
    			Set<UUID> trusted = new HashSet<>();
    			for (String id : builders) addUUID(trusted, id);
    			for (String id : managers) addUUID(trusted, id);
    			trusted.remove(owner);
    			found.add(new GpClaim(owner, claim.getOwnerName(), lesser.getWorld().getName(), chunks, trusted));
    		}
    		// 2. Written off the server thread, all in one transaction; the count said once everything is written
    		instance.executeAsync(() -> {
    			int imported = 0;
    			int skipped = 0;
    			Map<UUID, Integer> nextId = new HashMap<>();
    			try (Connection connection = instance.getDataSource().getConnection()) {
    				connection.setAutoCommit(false);
    				try (PreparedStatement stmt = connection.prepareStatement(
    						"INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
    					Set<String> taken = new HashSet<>();
    					for (GpClaim gp : found) {
    						World world = Bukkit.getWorld(gp.world());
    						if (world == null) { skipped++; continue; }
    						Set<Chunk> chunks = new CustomSet<>();
    						boolean free = true;
    						for (int[] c : gp.chunks()) {
    							Chunk chunk = chunkAt(world, c[0], c[1]);
    							String key = gp.world() + ";" + c[0] + ";" + c[1];
    							// Not a chunk another claim has, nor one an earlier claim of this import took
    							if (listClaims.containsKey(chunk) || taken.contains(key)) free = false;
    							chunks.add(chunk);
    						}
    						if (!free || chunks.isEmpty()) { skipped++; continue; }
    						for (int[] c : gp.chunks()) taken.add(gp.world() + ";" + c[0] + ";" + c[1]);
    						// One number per claim of an owner: findFreeId does not see the rows of this import
    						int id = nextId.computeIfAbsent(gp.owner(), this::findFreeId);
    						nextId.put(gp.owner(), id + 1);
    						Location loc = getCenterLocationOfChunkSync(chunks.iterator().next());
    						Set<UUID> members = new HashSet<>(gp.trusted());
    						members.add(gp.owner());
    						stmt.setInt(1, id);
    						stmt.setString(2, gp.owner().toString());
    						stmt.setString(3, gp.ownerName() == null ? gp.owner().toString() : gp.ownerName());
    						stmt.setString(4, "claim-" + id);
    						stmt.setString(5, instance.getLanguage().getMessage("default-description"));
    						stmt.setString(6, serializeChunks(chunks));
    						stmt.setString(7, gp.world());
    						stmt.setString(8, getLocationString(loc));
    						stmt.setString(9, joinUUIDs(members));
    						stmt.setString(10, instance.getSettings().getDefaultValuesCode("all"));
    						stmt.setString(11, "");
    						stmt.addBatch();
    						imported++;
    					}
    					if (imported > 0) stmt.executeBatch();
    					connection.commit();
    				} catch (SQLException e) {
    					connection.rollback();
    					throw e;
    				} finally {
    					connection.setAutoCommit(true);
    				}
    			} catch (SQLException e) {
    				instance.getLogger().severe("Failed to import the claims of GriefPrevention, nothing was imported: " + e.getMessage());
    				e.printStackTrace();
    				instance.executeSync(() -> sender.sendMessage(instance.getLanguage().getMessage("error")));
    				return;
    			}
    			int done = imported;
    			instance.getLogger().info("GriefPrevention import: " + done + " claims imported, " + skipped + " skipped (chunks already claimed, or world not loaded).");
    			instance.executeSync(() -> {
    				sender.sendMessage(getNumberSeparate(String.valueOf(done))+" imported claims, reloading..");
    				Bukkit.dispatchCommand(sender, "scs reload");
    			});
    		});
    	});
    }

    /** Adds a UUID written as text to a set, if it is one (GriefPrevention also lists "public" and permissions). */
    private static void addUUID(Set<UUID> ids, String text) {
    	try {
    		ids.add(UUID.fromString(text));
    	} catch (IllegalArgumentException | NullPointerException e) {
    		// not a player
    	}
    }

    /**
     * Copies the claims and players of the local file (storage.db) into the MySQL database in use. The local file is
     * read in full first; the copy goes only into a MySQL database that holds no claim (players already there are kept,
     * the others added), in one
     * transaction, and nothing is ever emptied: the command used to empty the MySQL tables before even opening the
     * local file, so a second run, or a run with a missing local file, erased every claim of the network.
     *
     * @param sender who asked, told how it went
     */
    public void transferClaims(CommandSender sender) {
    	java.util.function.Consumer<String> tell = m -> instance.executeSync(() -> sender.sendMessage(m));
    	instance.executeAsync(() -> {
    		// 1. The source, read in full before anything is written
    		List<Object[]> claimRows = new ArrayList<>();
    		List<String[]> playerRows = new ArrayList<>();
    		File localFile = new File(instance.getDataFolder(), "storage.db");
    		if (!localFile.isFile()) {
    			tell.accept(instance.getLanguage().getMessage("transfer-source-unreadable"));
    			return;
    		}
            HikariConfig localConfig = new HikariConfig();
            localConfig.setJdbcUrl("jdbc:sqlite:" + localFile.getAbsolutePath());
            localConfig.setDriverClassName("org.sqlite.JDBC");
            localConfig.setPoolName("SCS-transfer-source");
            localConfig.setMaximumPoolSize(1);
            try (HikariDataSource localDataSource = new HikariDataSource(localConfig);
                 Connection localConn = localDataSource.getConnection()) {
            	try (PreparedStatement selectStmt = localConn.prepareStatement("SELECT id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, for_sale, sale_price, bans FROM scs_claims_1");
            		 ResultSet rs = selectStmt.executeQuery()) {
            		while (rs.next()) {
            			claimRows.add(new Object[] { rs.getInt("id_claim"), rs.getString("owner_uuid"), rs.getString("owner_name"), rs.getString("claim_name"),
            					rs.getString("claim_description"), rs.getString("chunks"), rs.getString("world_name"), rs.getString("location"),
            					rs.getString("members"), rs.getString("permissions"), rs.getInt("for_sale"), rs.getDouble("sale_price"), rs.getString("bans") });
            		}
            	}
            	try (PreparedStatement selectStmt = localConn.prepareStatement("SELECT uuid_server, uuid_mojang, player_name, player_head, player_textures FROM scs_players");
            		 ResultSet rs = selectStmt.executeQuery()) {
            		while (rs.next()) {
            			playerRows.add(new String[] { rs.getString("uuid_server"), rs.getString("uuid_mojang"), rs.getString("player_name"), rs.getString("player_head"), rs.getString("player_textures") });
            		}
            	}
            } catch (Exception e) {
                instance.getLogger().severe("Failed to read the local database for the transfer: " + e.getMessage());
                tell.accept(instance.getLanguage().getMessage("transfer-source-unreadable"));
                return;
            }

            // 2. The destination must have no claim (the players online are already in it: only the missing ones
            // are added), 3. then the whole copy in one transaction
            int playersCopied = 0;
            try (Connection remoteConn = instance.getDataSource().getConnection()) {
            	try (Statement stmt = remoteConn.createStatement(); ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM scs_claims_1")) {
            		if (rs.next() && rs.getLong(1) > 0) {
            			instance.getLogger().warning("Transfer refused: the MySQL table scs_claims_1 already has " + rs.getLong(1) + " rows. Nothing was changed.");
            			tell.accept(instance.getLanguage().getMessage("transfer-destination-not-empty").replace("%table%", "scs_claims_1"));
            			return;
            		}
            	}
            	Set<String> knownPlayers = new HashSet<>();
            	try (Statement stmt = remoteConn.createStatement(); ResultSet rs = stmt.executeQuery("SELECT uuid_server FROM scs_players")) {
            		while (rs.next()) knownPlayers.add(rs.getString(1));
            	}
            	remoteConn.setAutoCommit(false);
            	try (PreparedStatement insertClaim = remoteConn.prepareStatement(
            			"INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, for_sale, sale_price, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
            		 PreparedStatement insertPlayer = remoteConn.prepareStatement(
            			"INSERT INTO scs_players (uuid_server, uuid_mojang, player_name, player_head, player_textures) VALUES (?, ?, ?, ?, ?)")) {
            		for (Object[] row : claimRows) {
            			insertClaim.setInt(1, (Integer) row[0]);
            			for (int k = 1; k <= 9; k++) insertClaim.setString(k + 1, (String) row[k]);
            			insertClaim.setInt(11, (Integer) row[10]);
            			insertClaim.setDouble(12, (Double) row[11]);
            			insertClaim.setString(13, (String) row[12]);
            			insertClaim.addBatch();
            		}
            		for (String[] row : playerRows) {
            			if (row[0] == null || !knownPlayers.add(row[0])) continue;
            			for (int k = 0; k < 5; k++) insertPlayer.setString(k + 1, row[k]);
            			insertPlayer.addBatch();
            			playersCopied++;
            		}
            		if (!claimRows.isEmpty()) insertClaim.executeBatch();
            		if (playersCopied > 0) insertPlayer.executeBatch();
            		remoteConn.commit();
            	} catch (SQLException e) {
            		remoteConn.rollback();
            		throw e;
            	} finally {
            		remoteConn.setAutoCommit(true);
            	}
            } catch (SQLException e) {
                instance.getLogger().severe("Failed to transfer the claims to the MySQL database, nothing was copied: " + e.getMessage());
                e.printStackTrace();
                tell.accept(instance.getLanguage().getMessage("error"));
                return;
            }
            instance.getLogger().info(getNumberSeparate(String.valueOf(claimRows.size())) + " claims transferred.");
            instance.getLogger().info(getNumberSeparate(String.valueOf(playersCopied)) + " players transferred (" + (playerRows.size() - playersCopied) + " already there).");
            tell.accept(instance.getLanguage().getMessage("transfer-done").replace("%claims%", getNumberSeparate(String.valueOf(claimRows.size()))).replace("%players%", getNumberSeparate(String.valueOf(playersCopied))));
            instance.getLogger().info("Safe reloading..");
            instance.executeSync(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "scs reload"));
    	});
    }
    
    /**
     * Serializes a set of chunks into a Base64 encoded string.
     *
     * @param chunks The set of chunks to serialize.
     * @return A Base64 encoded string representing the serialized chunks, or null if an error occurs.
     */
    private String serializeChunks(Set<Chunk> chunks) {
        try (ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                ObjectOutputStream objectOutputStream = new ObjectOutputStream(byteArrayOutputStream)) {
            for (Chunk chunk : chunks) {
                objectOutputStream.writeInt(chunk.getX());
                objectOutputStream.writeInt(chunk.getZ());
            }
            objectOutputStream.flush();
            String encoded = Base64.getEncoder().encodeToString(byteArrayOutputStream.toByteArray());
            return encoded;
        } catch (Exception e) {
            instance.getLogger().severe("Failed to serialize chunks: " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Loads the claims from the database, when the plugin starts.
     */
    public void loadClaims() {
    	ReadClaims read = readClaims(true);
    	if (read.complete()) {
    		installClaims(read.maps());
    		return;
    	}
    	// Never open: a database that does not answer at the start left every claim unprotected for the whole
    	// session, and their chunks free to claim again. Every chunk counts as claimed until the claims are read.
    	installClaims(new ClaimMaps(new LockedClaimMap(newLockedClaim("locked"), w -> instance.getSettings().getWorldMode(w) != WorldMode.DISABLED),
    			new ConcurrentHashMap<>(), new ConcurrentHashMap<>()));
    	claimsLocked = true;
    	instance.getLogger().severe("The claims could not be read from the database: every chunk is protected and nothing can be claimed until they are. Trying again every 10 seconds.");
    	scheduleClaimsRetry();
    }

    /**
     * Whether the claims could not be read at the start and are still not: every chunk counts as claimed meanwhile.
     *
     * @return true while the claims are locked
     */
    public boolean isClaimsLocked() {
    	return claimsLocked;
    }

    /**
     * The number of claims the last load could not read: their chunks are protected, the claims cannot be used.
     *
     * @return that number
     */
    public int getUnreadableClaimsCount() {
    	return unreadableClaims;
    }

    /**
     * Reads the claims again in 10 seconds, as long as they could not be read since the start.
     */
    private void scheduleClaimsRetry() {
    	instance.executeAsyncLater(() -> {
    		if (!claimsLocked || !instance.isEnabled()) return;
    		Reloaded reloaded;
    		try {
    			reloaded = reloadClaims(null);
    		} catch (Throwable t) {
    			instance.getLogger().severe("The claims could not be read again: " + t);
    			reloaded = new Reloaded(false, null);
    		}
    		if (!reloaded.read()) {
    			scheduleClaimsRetry();
    			return;
    		}
    		instance.getLogger().info("The claims could be read: they are protected as usual again.");
    		for (Player p : Bukkit.getOnlinePlayers()) {
    			CPlayer cPlayer = instance.getPlayerMain().getCPlayer(p.getUniqueId());
    			if (cPlayer != null) cPlayer.setClaimsCount(getPlayerClaimsCount(p.getUniqueId()));
    			instance.executeEntitySync(p, () -> instance.getBossBars().activeBossBar(p, p.getLocation().getChunk()));
    		}
    	}, 10000);
    }

    /**
     * A claim of the server that allows nothing but entering to anyone without a bypass, and that no owner list holds: the
     * claim every chunk belongs to while the claims are locked, or the one that keeps the chunks of an unreadable
     * claim protected.
     *
     * @param name its name
     * @return the claim
     */
    private Claim newLockedClaim(String name) {
    	Map<String, LinkedHashMap<String, Boolean>> perms = new HashMap<>();
    	instance.getSettings().getDefaultValues().forEach((role, values) -> {
    		LinkedHashMap<String, Boolean> none = new LinkedHashMap<>();
    		// Players may still walk in (a locked server where nobody can move helps nobody); nothing else
    		values.keySet().forEach(k -> none.put(k, k.equals("Enter")));
    		perms.put(role, none);
    	});
    	return new Claim(SERVER_UUID, new CustomSet<>(), "*", new CustomSet<>(), null, name, "", perms, false, 0, new CustomSet<>(), 0);
    }

    /** What a reload of the claims did: whether they were read, and the database it replaced (null if none). */
    public record Reloaded(boolean read, HikariDataSource previous) {}

    /** The claims a load read, and whether it read them all (the database answered to the end). */
    private record ReadClaims(ClaimMaps maps, boolean complete) {}

    /**
     * Reads every claim again (/scs reload) and puts them in place of the current ones in one step: the current claims
     * keep protecting their chunks until then (they used to be cleared first, and nothing was protected until the
     * database had answered), and the changes asked meanwhile wait for the swap ({@link #claimsLock}). A database the
     * config now names is put in use in that same step. When the claims cannot be read, the current ones stay, and so
     * does the database.
     *
     * @param replacement the database to read the claims from and to use from now on, or null to keep the current one
     * @return whether the claims were read, and the database used before when it was replaced (to close once idle)
     */
    public Reloaded reloadClaims(HikariDataSource replacement) {
    	Reloaded result;
    	if (lazyChunks || Bukkit.isPrimaryThread()) {
    		result = swapClaims(replacement);
    	} else {
    		// Without World#getChunkAt(x, z, false) (before 1.19.4) a claim's chunks are taken from the server thread,
    		// which a caller of the API there could be keeping busy waiting for the claims: the swap is made there.
    		CompletableFuture<Reloaded> done = new CompletableFuture<>();
    		instance.executeSync(() -> {
    			try {
    				done.complete(swapClaims(replacement));
    			} catch (Throwable t) {
    				done.completeExceptionally(t);
    			}
    		});
    		result = done.join();
    	}
    	if (!result.read()) return result;
    	// A world that loaded while the claims were read registered its claims in the maps replaced since.
    	for (String worldName : new ArrayList<>(pendingWorldClaims.keySet())) {
    		World world = Bukkit.getWorld(worldName);
    		if (world != null) loadPendingClaims(world);
    	}
    	refreshMaps();
    	keepChunksLoaded(listClaims.keySet());
    	return result;
    }

    /**
     * Reads the claims and puts them in place, alone: no claim changes meanwhile.
     */
    private Reloaded swapClaims(HikariDataSource replacement) {
    	claimsLock.writeLock().lock();
    	HikariDataSource previous = replacement == null ? null : instance.replaceDataSource(replacement);
    	boolean swapped = false;
    	try {
    		ReadClaims read = readClaims(false);
    		if (!read.complete()) return new Reloaded(false, null);
    		installClaims(read.maps());
    		claimsLocked = false;
    		swapped = true;
    		return new Reloaded(true, previous);
    	} finally {
    		// Not read (or failed while reading): the database in use stays the one the current claims come from.
    		if (!swapped && replacement != null) instance.replaceDataSource(previous);
    		claimsLock.writeLock().unlock();
    	}
    }

    /**
     * Puts the claims of a load in use, in place of the ones before.
     */
    private void installClaims(ClaimMaps maps) {
    	playerClaims = maps.byOwner();
    	pendingWorldClaims = maps.pending();
    	listClaims = maps.byChunk();
    }

    /**
     * The markers of the claims on the maps (Dynmap, BlueMap, Pl3xMap), drawn again for the claims as they are now,
     * or removed when the map is no longer used.
     */
    private void refreshMaps() {
    	CustomSet<Claim> claims = getAllClaims();
    	if (instance.getDynmap() != null) {
    		instance.getDynmap().clearMarkers();
    		if (instance.getSettings().getBooleanSetting("dynmap")) claims.forEach(c -> instance.getDynmap().createClaimZone(c));
    	}
    	if (instance.getBluemap() != null) {
    		if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().reload();
    		else instance.getBluemap().clearMarkers();
    	}
    	if (instance.getPl3xMap() != null) {
    		if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().reload();
    		else instance.getPl3xMap().clearMarkers();
    	}
    }

    /**
     * Puts a claim read from the database in claim maps: the ones a load builds, or the current ones (a claim whose
     * world loads later).
     *
     * @param claim the claim
     * @param byChunk the claims by chunk
     * @param byOwner the claims by owner
     * @param show whether its map markers and kept chunks are set now (a reload sets them for every claim at the end)
     * @param bossBars whether the boss bars of the players in it are updated (not while the claims are read in bulk)
     */
    private void addClaim(Claim claim, ClaimChunkMap byChunk, Map<UUID, CustomSet<Claim>> byOwner, boolean show, boolean bossBars) {
    	Set<Chunk> chunks = claim.getChunks();

    	// Add chunks
    	chunks.forEach(c -> byChunk.put(c, claim));

    	if (show) {
    		// Maps
    		if (instance.getSettings().getBooleanSetting("dynmap") && instance.getDynmap() != null) instance.getDynmap().createClaimZone(claim);
    		if (instance.getSettings().getBooleanSetting("bluemap") && instance.getBluemap() != null) instance.getBluemap().createClaimZone(claim);
    		if (instance.getSettings().getBooleanSetting("pl3xmap") && instance.getPl3xMap() != null) instance.getPl3xMap().createClaimZone(claim);

    		// Keep chunks loaded
    		keepChunksLoaded(chunks);
    	}

    	// Add claim to owner
    	if (claim.getOwner() != null) {
    		byOwner.computeIfAbsent(claim.getUUID(), k -> new CustomSet<>()).add(claim);
    	}

    	// Enable bossbar
    	if (bossBars) instance.getBossBars().activateBossBar(chunks);
    }

    /**
     * Reads a claim's settings as the database stores them ("natural:0101...;visitors:...;members:..."), by
     * position in the order of the config.
     *
     * @param stored the stored settings
     * @return the settings by role, or null if a role is missing or does not have a value for each setting
     */
    private Map<String, LinkedHashMap<String, Boolean>> parsePermissions(String stored) {
    	return parsePermissions(stored, false);
    }

    /**
     * Reads a claim's settings as the database stores them.
     *
     * @param stored the stored settings
     * @param lenient whether a missing role or value takes its default value (else the answer is null)
     * @return the settings by role
     */
    private Map<String, LinkedHashMap<String, Boolean>> parsePermissions(String stored, boolean lenient) {
    	Map<String, String> byRole = new HashMap<>();
    	if (stored != null) {
    		for (String part : stored.split(";")) {
    			String[] kv = part.split(":");
    			if (kv.length == 2) byRole.put(kv[0], kv[1]);
    		}
    	}
    	Map<String, LinkedHashMap<String, Boolean>> perms = new HashMap<>();
    	for (Map.Entry<String, LinkedHashMap<String, Boolean>> role : instance.getSettings().getDefaultValues().entrySet()) {
    		String bits = byRole.get(role.getKey());
    		if (bits == null && !lenient) return null;
    		LinkedHashMap<String, Boolean> values = new LinkedHashMap<>();
    		int index = 0;
    		for (Map.Entry<String, Boolean> setting : role.getValue().entrySet()) {
    			if (bits != null && index < bits.length()) {
    				values.put(setting.getKey(), bits.charAt(index) == '1');
    			} else {
    				if (!lenient) return null;
    				values.put(setting.getKey(), setting.getValue());
    			}
    			index++;
    		}
    		perms.put(role.getKey(), values);
    	}
    	return perms;
    }

    /** The file that keeps the order the claims' settings were last written in. */
    private File settingsOrderFile() {
    	return new File(instance.getDataFolder(), "settings-order.yml");
    }

    /**
     * The order of default-values-settings the stored settings were last written in, by role.
     *
     * @return the setting names by role, or null when it was never saved (or cannot be read)
     */
    private Map<String, List<String>> readSettingsOrder() {
    	File file = settingsOrderFile();
    	if (!file.isFile()) return null;
    	org.bukkit.configuration.file.YamlConfiguration yaml = instance.loadYamlStrict(file, null);
    	if (yaml == null) return null;
    	Map<String, List<String>> order = new HashMap<>();
    	for (String role : yaml.getKeys(false)) {
    		order.put(role, yaml.getStringList(role));
    		LinkedHashMap<String, Boolean> now = instance.getSettings().getDefaultValues().get(role);
    		if (now != null && !new ArrayList<>(now.keySet()).equals(order.get(role))) {
    			instance.getLogger().info("The settings of default-values-settings." + role + " changed order in config.yml: the claims' settings are read by name.");
    		}
    	}
    	return order;
    }

    /**
     * Saves the order of default-values-settings the settings are stored in now.
     */
    private void saveSettingsOrder() {
    	org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
    	yaml.options().header("Written by SimpleClaimSystem, do not edit: the order of default-values-settings\n"
    			+ "the claims' settings are stored in. If config.yml's order changes, they are read by name.");
    	instance.getSettings().getDefaultValues().forEach((role, values) -> yaml.set(role, new ArrayList<>(values.keySet())));
    	try {
    		yaml.save(settingsOrderFile());
    	} catch (java.io.IOException e) {
    		instance.getLogger().warning("Could not save settings-order.yml: " + e.getMessage());
    	}
    }

    /**
     * A role's stored settings, in the order of the config: rewritten by name when they were written in another order.
     *
     * @param role the role
     * @param bits the stored characters
     * @param savedOrder the order they were written in, by role (null if unknown: taken as the current order)
     * @return the characters in the current order
     */
    private String remapSettingsOrder(String role, String bits, Map<String, List<String>> savedOrder) {
    	if (savedOrder == null || bits == null) return bits;
    	List<String> old = savedOrder.get(role);
    	LinkedHashMap<String, Boolean> defaults = instance.getSettings().getDefaultValues().get(role);
    	if (old == null || old.isEmpty() || defaults == null) return bits;
    	List<String> now = new ArrayList<>(defaults.keySet());
    	if (now.equals(old)) return bits;
    	return fr.xyness.SCS.Utils.SettingsOrder.remap(old, now, bits, instance.getSettings().getDefaultValuesCode(role));
    }

    /**
     * Keeps the chunks of a claim whose row could not be read protected: they belong to a locked claim that allows
     * nothing and that no owner list holds, until the row is fixed and the claims read again.
     *
     * @param row the row, at the claim
     * @param maps the claims being read
     * @param error what went wrong
     */
    private void quarantineClaim(ResultSet row, ClaimMaps maps, Exception error) {
    	String rowId = "?";
    	try {
    		rowId = String.valueOf(row.getInt("id"));
    		World world = Bukkit.getWorld(row.getString("world_name"));
    		byte[] data = Base64.getDecoder().decode(row.getString("chunks"));
    		Claim locked = newLockedClaim("unreadable-" + rowId);
    		Set<Chunk> chunks = new CustomSet<>();
    		if (world != null) {
    			try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data))) {
    				while (true) {
    					try {
    						chunks.add(chunkAt(world, in.readInt(), in.readInt()));
    					} catch (EOFException e) {
    						break;
    					}
    				}
    			}
    		}
    		locked.setChunks(chunks);
    		chunks.forEach(c -> maps.byChunk().put(c, locked));
    		instance.getLogger().severe("The claim of row id " + rowId + " could not be read (" + error + "): its " + chunks.size() + " chunks are protected, the claim cannot be used until the row is fixed.");
    	} catch (Exception e) {
    		instance.getLogger().severe("The claim of row id " + rowId + " could not be read (" + error + "), nor its chunks (" + e + "): they are not protected.");
    	}
    }

    /**
     * Reads the claims from the database into new maps, the current ones untouched.
     *
     * @param starting whether the plugin is starting (each claim's markers and kept chunks are set as it is read)
     * @return the claims read, and whether the database answered to the end
     */
    private ReadClaims readClaims(boolean starting) {
    	instance.getLogger().info("Loading claims...");
    	ClaimMaps maps = new ClaimMaps(new ClaimChunkMap(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>());
    	boolean complete = true;

    	StringBuilder natural = new StringBuilder();
    	StringBuilder visitors = new StringBuilder();
    	StringBuilder members_ = new StringBuilder();

    	LinkedHashMap<String, Boolean> naturalDefaults = instance.getSettings().getDefaultValues().get("natural");
    	LinkedHashMap<String, Boolean> visitorsDefaults = instance.getSettings().getDefaultValues().get("visitors");
    	LinkedHashMap<String, Boolean> membersDefaults = instance.getSettings().getDefaultValues().get("members");

        for (Boolean val : naturalDefaults.values()) {
            natural.append(val ? "1" : "0");
        }

        for (Boolean val : visitorsDefaults.values()) {
            visitors.append(val ? "1" : "0");
        }

        for (Boolean val : membersDefaults.values()) {
            members_.append(val ? "1" : "0");
        }
        
        instance.getSettings().setDefaultValuesCode(natural.toString(),"natural");
        instance.getSettings().setDefaultValuesCode(visitors.toString(),"visitors");
        instance.getSettings().setDefaultValuesCode(members_.toString(),"members");

        // The order the settings were written in last time: if config.yml's order changed since, they are read by name
        Map<String, List<String>> savedOrder = readSettingsOrder();
        boolean prepassDone = false;

        // Checking permissions (for update or new features)
        try (Connection connection = instance.getDataSource().getConnection()) {
            connection.setAutoCommit(false); // Start transaction
            String insertQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE id = ?";
            String updateQuery = "UPDATE scs_claims_1 SET members = ?, bans = ? WHERE id = ?";
            try (PreparedStatement preparedStatement = connection.prepareStatement(insertQuery);
            	 PreparedStatement preparedStatement2 = connection.prepareStatement(updateQuery)) {
                String getQuery = "SELECT * FROM scs_claims_1";
                try (PreparedStatement stat = connection.prepareStatement(getQuery);
                     ResultSet resultSet = stat.executeQuery()) {

                    int batchCount = 0;
                    int batchCount2 = 0;

                    while (resultSet.next()) {
                    	
                    	// Get id 
                    	int id = resultSet.getInt("id");
                    	
                        // Check for update
                        boolean[] isToUpdate = {false};
                    	
                    	String[] parts;
                        // Members data
                        String s_members = resultSet.getString("members");
                        CustomSet<UUID> members = new CustomSet<>();
                        if (!s_members.isBlank()) {
                            parts = s_members.split(";");
                            for (String m : parts) {
                                UUID uuid = null;
                                try {
                                    uuid = UUID.fromString(m);
                                } catch (IllegalArgumentException e) {
                                    uuid = Bukkit.getOfflinePlayer(m).getUniqueId();
                                    isToUpdate[0] = true;
                                }
                                members.add(uuid);
                            }
                        }

                        // Banned players data
                        String s_bans = resultSet.getString("bans");
                        CustomSet<UUID> bans = new CustomSet<>();
                        if (!s_bans.isBlank()) {
                            parts = s_bans.split(";");
                            for (String m : parts) {
                                UUID uuid = null;
                                try {
                                    uuid = UUID.fromString(m);
                                } catch (IllegalArgumentException e) {
                                    uuid = Bukkit.getOfflinePlayer(m).getUniqueId();
                                    isToUpdate[0] = true;
                                }
                                bans.add(uuid);
                            }
                        }
                        
                        if(isToUpdate[0]) {
                        	String members_new = members.stream()
                                    .map(UUID::toString)
                                    .collect(Collectors.joining(";"));
                        	preparedStatement2.setString(1, members_new);
                        	String bans_new = bans.stream()
                                    .map(UUID::toString)
                                    .collect(Collectors.joining(";"));
                        	preparedStatement2.setString(2, bans_new);
                        	preparedStatement2.setInt(3, id);
                        	preparedStatement2.addBatch();
                        	batchCount2++;
                        }
                        
                        // Check permissions for update
                        String perms = resultSet.getString("permissions");
                        parts = perms.split(";");
                        if(parts.length != 3) continue;
                        
                        // Set into map
                        Map<String,String> permList = new HashMap<>();
                        for(String s : parts) {
                        	String[] parts2 = s.split(":");
                        	if(parts2.length != 2) continue;
                        	permList.put(parts2[0], parts2[1]);
                        }
                        
                        StringBuilder final_perm = new StringBuilder();
                        
                        for (Map.Entry<String, String> entry : permList.entrySet()) {
                        	String key = entry.getKey();
                        	String perm = remapSettingsOrder(key, entry.getValue(), savedOrder);
                        	
                        	int defaultLength = instance.getSettings().getDefaultValuesCode(key).length();
                        	
                        	StringBuilder permCompleted = new StringBuilder(perm);
                        	if (perm.length() != defaultLength) {
                                int diff = defaultLength - perm.length();
                                
                                if (diff < 0) {
                                    for (int i = 0; i < perm.length() - diff; i++) {
                                        if (perm.length() + i < defaultLength) {
                                            permCompleted.append(instance.getSettings().getDefaultValuesCode(key).charAt(perm.length() + i));
                                        } else {
                                            break;
                                        }
                                    }
                                } else {
                                    for (int i = 0; i < diff; i++) {
                                        if (perm.length() + i < defaultLength) {
                                            permCompleted.append(instance.getSettings().getDefaultValuesCode(key).charAt(perm.length() + i));
                                        } else {
                                            break;
                                        }
                                    }
                                }
                        	}
                        	
                        	if(final_perm.toString().isBlank()) {
                        		final_perm.append(key+":"+permCompleted.toString());
                        	} else {
                        		final_perm.append(";"+key+":"+permCompleted.toString());
                        	}
                        	
                        }

                        String permFinal = final_perm.toString();
                        preparedStatement.setString(1, permFinal);
                        preparedStatement.setInt(2, id);
                        preparedStatement.addBatch();
                        batchCount++;

                    }

                    if (batchCount2 > 0) {
                        preparedStatement2.executeBatch();
                        connection.commit(); // Commit transaction
                    }
                    
                    if (batchCount > 0) {
                        preparedStatement.executeBatch();
                        connection.commit(); // Commit transaction
                    }
                    prepassDone = true;
                }
            } catch (SQLException e) {
                connection.rollback(); // Rollback transaction in case of error
                instance.getLogger().severe("Failed to update claim permissions during load, rolled back: " + e.getMessage());
                e.printStackTrace();
            }
        } catch (SQLException e) {
            instance.getLogger().severe("Failed to get database connection for claim permission update: " + e.getMessage());
            e.printStackTrace();
        } catch (RuntimeException e) {
            // The claims are still read below, each row on its own
            instance.getLogger().severe("Failed to update claim permissions during load: " + e);
        }

        int[] i = {0};
        int[] unreadable = {0};
        int max_i = 0;
        int protected_areas_count = 0;
        // While the claims are read in bulk, their boss bars wait: each online player's is set once at the end of a
        // reload (a refresh per claim queued one task per claim). A claim registered later, with its world, sets them.
        try (Connection connection = instance.getDataSource().getConnection()) {
            String getQuery = "SELECT * FROM scs_claims_1";
            try (PreparedStatement preparedStatement = connection.prepareStatement(getQuery)) {
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    while (resultSet.next()) {
                        max_i++;
                        try {

                        // General data
                        String uuid_string = resultSet.getString("owner_uuid");
                        UUID uuid_owner = (uuid_string.equals("none") || uuid_string.equals("aucun")) ? SERVER_UUID : UUID.fromString(uuid_string);
                        String permissions = resultSet.getString("permissions");
                        String name = resultSet.getString("claim_name");
                        String description = resultSet.getString("claim_description");
                        int id = resultSet.getInt("id_claim");
                        String owner = resultSet.getString("owner_name");
                        if (uuid_owner.equals(SERVER_UUID)) protected_areas_count++;

                        // World data (the world itself is looked up when the claim is registered, below)
                        String world_name = resultSet.getString("world_name");

                        // Location data
                        String[] parts = resultSet.getString("location").split(";");
                        double L_X = Double.parseDouble(parts[0]);
                        double L_Y = Double.parseDouble(parts[1]);
                        double L_Z = Double.parseDouble(parts[2]);
                        float L_Yaw = (float) Double.parseDouble(parts[3]);
                        float L_Pitch = (float) Double.parseDouble(parts[4]);

                        // Members data
                        String s_members = resultSet.getString("members");
                        CustomSet<UUID> members = new CustomSet<>();
                        if (!s_members.isBlank()) {
                            parts = s_members.split(";");
                            for (String m : parts) {
                                UUID uuid = null;
                                try {
                                    uuid = UUID.fromString(m);
                                } catch (IllegalArgumentException e) {
                                	instance.info("Error when loading uuid, id claim: " + String.valueOf(id) + ", uuid: " + m);
                                    continue;
                                }
                                members.add(uuid);
                            }
                        }

                        // Banned players data
                        String s_bans = resultSet.getString("bans");
                        CustomSet<UUID> bans = new CustomSet<>();
                        if (!s_bans.isBlank()) {
                            parts = s_bans.split(";");
                            for (String m : parts) {
                                UUID uuid = null;
                                try {
                                    uuid = UUID.fromString(m);
                                } catch (IllegalArgumentException e) {
                                	instance.info("Error when loading uuid, id claim: " + String.valueOf(id) + ", uuid: " + m);
                                    continue;
                                }
                                bans.add(uuid);
                            }
                        }

                        // Permissions data: what the row says, the default value for what it does not say. A
                        // claim with incomplete settings used to be left out (unprotected), or stopped the plugin.
                        Map<String,LinkedHashMap<String, Boolean>> parsedPerms = parsePermissions(permissions);
                        if (parsedPerms == null) {
                        	instance.info("Incomplete settings, default values used for the missing ones, id claim: " + String.valueOf(id));
                        	parsedPerms = parsePermissions(permissions, true);
                        }
                        final Map<String,LinkedHashMap<String, Boolean>> perms = parsedPerms;

                        // Economy data
                        boolean sale = resultSet.getBoolean("for_sale");
                        long price = resultSet.getLong("sale_price");

                        // Chunks data: their coordinates only
                        String chunksData = resultSet.getString("chunks");
                        List<int[]> coords = new ArrayList<>();
                        try {
                            byte[] data = Base64.getDecoder().decode(chunksData);
                            try (ObjectInputStream objectInputStream = new ObjectInputStream(new ByteArrayInputStream(data))) {
                                while (true) {
                                    try {
                                        coords.add(new int[] { objectInputStream.readInt(), objectInputStream.readInt() });
                                    } catch (EOFException e) {
                                        break;
                                    }
                                }
                            }
                        } catch (Exception e) {
                            instance.getLogger().severe("Failed to deserialize chunk data during claim load: " + e.getMessage());
                            e.printStackTrace();
                        }

                        // Builds the claim in its world. Its chunks are known by their coordinates and none is
                        // loaded: they used to be, one by one, synchronously on Paper, and on Folia a claim was only
                        // protected once every one of its chunks had loaded.
                        Function<World, Claim> build = world -> {
                            Location location = new Location(world, L_X, L_Y, L_Z, L_Yaw, L_Pitch);
                            Set<Chunk> chunks = new CustomSet<>();
                            for (int[] c : coords) {
                                chunks.add(chunkAt(world, c[0], c[1]));
                            }
                            return new Claim(uuid_owner, chunks, owner, new CustomSet<>(members), location, name, description, new LinkedHashMap<>(perms), sale, price, new CustomSet<>(bans), id);
                        };

                        // A world that is not loaded is never created here (a deleted world would be generated again):
                        // its claims wait for it to load, if it ever does, and then join the claims in use at that time.
                        World world = Bukkit.getWorld(world_name);
                        if (world == null) {
                        	maps.pending().computeIfAbsent(world_name, k -> Collections.synchronizedList(new ArrayList<>()))
                        		.add(new PendingClaim(uuid_owner, id, name, w -> addClaim(build.apply(w), listClaims, playerClaims, true, true)));
                        	continue;
                        }
                        i[0]++;
                        addClaim(build.apply(world), maps.byChunk(), maps.byOwner(), starting, false);
                        } catch (Exception rowError) {
                        	// One unreadable row never stops the load nor leaves its chunks open
                        	unreadable[0]++;
                        	quarantineClaim(resultSet, maps, rowError);
                        }
                    }
                }
            } catch (SQLException e) {
                complete = false;
                instance.getLogger().severe("Failed to query claims from database: " + e.getMessage());
                e.printStackTrace();
            }

        } catch (SQLException e1) {
            complete = false;
            instance.getLogger().severe("Failed to get database connection for loading claims: " + e1.getMessage());
			e1.printStackTrace();
		}

        if (!complete && !starting) {
        	instance.getLogger().severe("The claims could not be read again: the claims loaded before stay in use.");
        	return new ReadClaims(maps, false);
        }
        instance.getLogger().info("Loaded " + getNumberSeparate(String.valueOf(i[0])) + "/" + getNumberSeparate(String.valueOf(max_i)) + " claims (" + getNumberSeparate(String.valueOf(protected_areas_count)) + " protected areas)");
        if (complete) unreadableClaims = unreadable[0];
        // Every stored setting is in the current order now: it is the one to read them in next time
        if (complete && prepassDone) saveSettingsOrder();
        if (unreadable[0] > 0) {
        	instance.getLogger().severe(getNumberSeparate(String.valueOf(unreadable[0])) + " claims could not be read: their chunks are protected, but they cannot be used until their rows are fixed (see above).");
        }
        if (!maps.pending().isEmpty()) {
        	maps.pending().forEach((worldName, claims) -> instance.getLogger().warning(getNumberSeparate(String.valueOf(claims.size()))
        			+ " claims are in the world '" + worldName + "', which is not loaded: they will be loaded with it."));
        }
        return new ReadClaims(maps, complete);
    }

    /**
     * Claims one chunk for a player who pays {@code price} for it. The chunk is reserved (two players never pay for
     * the same chunk), the money taken with the economy's answer checked, then the claim written; when it cannot be
     * written, the money goes back.
     *
     * @param player the player
     * @param cPlayer the player's data
     * @param chunk the chunk
     * @param price the price (0 when free)
     */
    public void buyAndCreateClaim(Player player, CPlayer cPlayer, Chunk chunk, double price) {
    	Set<Chunk> reserved = Set.of(chunk);
    	if (!reserveChunks(reserved)) {
    		instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("claim-in-progress")));
    		return;
    	}
    	chargeThen(player, price, () -> createClaim(player, chunk).whenComplete((success, ex) -> {
    		releaseChunks(reserved);
    		if (ex == null && Boolean.TRUE.equals(success)) {
    			instance.executeEntitySync(player, () -> {
    				sendPaid(player, price, "you-paid-claim");
    				int remainingClaims = cPlayer.getMaxClaims() - cPlayer.getClaimsCount();
    				player.sendMessage(instance.getLanguage().getMessage("create-claim-success").replace("%remaining-claims%", getNumberSeparate(String.valueOf(remainingClaims))));
    			});
    			if (instance.getSettings().getBooleanSetting("claim-particles")) displayChunks(player, new CustomSet<>(Set.of(chunk)), true, false);
    		} else {
    			giveBack(player, price, "A claim", ex);
    		}
    	}), () -> releaseChunks(reserved));
    }
    
    /**
     * Claims the chunks of a radius for a player who pays {@code price} for them, as {@link #buyAndCreateClaim}.
     *
     * @param player the player
     * @param cPlayer the player's data
     * @param chunks the chunks
     * @param radius the radius
     * @param price the price (0 when free)
     */
    public void buyAndCreateClaimRadius(Player player, CPlayer cPlayer, Set<Chunk> chunks, int radius, double price) {
    	if (chunks.isEmpty()) return;
    	if (!reserveChunks(chunks)) {
    		instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("claim-in-progress")));
    		return;
    	}
    	chargeThen(player, price, () -> createClaimRadius(player, new CustomSet<>(chunks), radius).whenComplete((success, ex) -> {
    		releaseChunks(chunks);
    		if (ex == null && Boolean.TRUE.equals(success)) {
    			if (instance.getSettings().getBooleanSetting("claim-particles")) {
    				displayChunkBorderWithRadius(player, radius);
    			}
    			// The new claim, by one of its chunks: no chunk is read where the player stands now.
    			Claim claim = getClaim(chunks.iterator().next());
    			String claimName = claim == null ? "" : claim.getName();
    			instance.executeEntitySync(player, () -> {
    				sendPaid(player, price, "you-paid-claim");
    				int remainingClaims = cPlayer.getMaxClaims() - cPlayer.getClaimsCount();
    				player.sendMessage(instance.getLanguage().getMessage("create-claim-radius-success").replace("%number%", getNumberSeparate(String.valueOf(chunks.size()))).replace("%remaining-claims%", getNumberSeparate(String.valueOf(remainingClaims))).replace("%claim-name%", claimName));
    			});
    		} else {
    			giveBack(player, price, "A radius claim", ex);
    		}
    	}), () -> releaseChunks(chunks));
    }
    
    /**
     * Adds a chunk to a claim for a player who pays {@code price} for it, as {@link #buyAndCreateClaim}.
     *
     * @param player the player
     * @param claim the claim
     * @param chunk the chunk
     * @param price the price (0 when free)
     */
    public void buyAndAddChunk(Player player, Claim claim, Chunk chunk, double price) {
    	Set<Chunk> reserved = Set.of(chunk);
    	if (!reserveChunks(reserved)) {
    		instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("claim-in-progress")));
    		return;
    	}
    	chargeThen(player, price, () -> addClaimChunk(claim, chunk).whenComplete((success, ex) -> {
    		releaseChunks(reserved);
    		if (ex == null && Boolean.TRUE.equals(success)) {
    			instance.executeEntitySync(player, () -> {
    				sendPaid(player, price, "you-paid-chunk");
    				player.sendMessage(instance.getLanguage().getMessage("add-chunk-successful")
    					.replace("%chunk%", "["+chunk.getWorld().getName()+";"+String.valueOf(chunk.getX())+";"+String.valueOf(chunk.getZ())+"]")
    					.replace("%claim-name%", claim.getName()));
    			});
    			if (instance.getSettings().getBooleanSetting("claim-particles")) displayChunks(player, new CustomSet<>(claim.getChunks()), true, false);
    		} else {
    			giveBack(player, price, "The addition of a chunk to claim '" + claim.getName() + "'", ex);
    		}
    	}), () -> releaseChunks(reserved));
    }
    
    /**
     * Tells a player what they paid, when they paid something.
     */
    private void sendPaid(Player player, double price, String key) {
    	if (price <= 0) return;
    	player.sendMessage(instance.getLanguage().getMessage(key).replace("%price%", formatMoney(price)).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
    }
    
    /**
     * After a paid action that could not be done: the money goes back and the player is told.
     */
    private void giveBack(Player player, double price, String what, Throwable ex) {
    	if (ex != null) {
    		instance.getLogger().severe(what + " failed: " + ex.getMessage());
    	}
    	if (price > 0) {
    		refund(player.getUniqueId(), player.getName(), price, what + " by " + player.getName());
    		instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("claim-refunded").replace("%price%", formatMoney(price)).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))));
    	} else {
    		instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
    	}
    }
    
    /**
     * The number of chunks a player's claims hold, by account.
     *
     * @param ownerId the player's UUID
     * @return the number of chunks
     */
    /**
     * Whether a chunk is in one of an owner's claims, by account.
     *
     * @param chunk the chunk
     * @param ownerId the owner
     * @return true if the chunk is one of theirs
     */
    public boolean isChunkOwnedBy(Chunk chunk, UUID ownerId) {
    	Claim claim = listClaims.get(chunk);
    	return claim != null && ownerId.equals(claim.getUUID()) && getPlayerClaims(ownerId).contains(claim);
    }

    /**
     * The number of chunks of an owner's claims.
     *
     * @param ownerId the owner
     * @return the number of chunks
     */
    public int countPlayerChunks(UUID ownerId) {
    	int count = 0;
    	for (Claim claim : new ArrayList<>(getPlayerClaims(ownerId))) {
    		count += claim.getChunks().size();
    	}
    	return count;
    }
    
    /**
     * Auto-claim of the chunk a player just walked, rode or teleported into. One copy for every server type: the
     * copies had drifted, two of them skipping the WorldGuard flag.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk (a real chunk: it is stored in the claim).
     * @param world The world name.
     */
    public void autoClaim(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        if (instance.getSettings().getWorldMode(world) == WorldMode.DISABLED) {
            player.sendMessage(instance.getLanguage().getMessage("autoclaim-world-disabled").replace("%world%", world));
            cPlayer.setClaimAuto("");
            return;
        }
        
        // WorldGuard regions that do not allow claims
        if (instance.getSettings().getBooleanSetting("worldguard") && !instance.getWorldGuard().checkFlagClaimInChunk(chunk)) {
            player.sendMessage(instance.getLanguage().getMessage("worldguard-cannot-claim-in-region"));
            return;
        }
    	
    	// Check if the chunk is already claimed
        if (checkIfClaimExists(chunk)) {
        	handleClaimConflict(player, chunk);
        	return;
        }
        
        // Check if there is chunk near
        if(!isAreaClaimFreeSync(chunk, cPlayer.getClaimDistance(), player.getUniqueId())) {
        	player.sendMessage(instance.getLanguage().getMessage("cannot-claim-because-claim-near"));
        	return;
        }
        
        // Check if the player can claim
        if (!cPlayer.canClaim()) {
        	player.sendMessage(instance.getLanguage().getMessage("cant-claim-anymore"));
            return;
        }
        
        // Check if the player can pay
        double price = 0;
        if (instance.getSettings().getBooleanSetting("economy") && instance.getSettings().getBooleanSetting("claim-cost")) {
            price = instance.getSettings().getBooleanSetting("claim-cost-multiplier") ? cPlayer.getMultipliedCost() : cPlayer.getCost();
            double balance = instance.getVault().getPlayerBalance(player);
            if (balance < price) {
            	player.sendMessage(instance.getLanguage().getMessage("buy-but-not-enough-money-claim").replace("%missing-price%", formatMoney(price - balance)).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
                return;
            }
        }
        
        // Create claim
        buyAndCreateClaim(player, cPlayer, chunk, price);
    }
    
    /**
     * Auto-adding of the chunk a player just walked, rode or teleported into to their target claim. One copy for
     * every server type, like {@link #autoClaim}.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk (a real chunk: it is stored in the claim).
     * @param world The world name.
     */
    public void autoAddChunk(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        if (instance.getSettings().getWorldMode(world) == WorldMode.DISABLED) {
            player.sendMessage(instance.getLanguage().getMessage("autoaddchunk-world-disabled").replace("%world%", world));
            cPlayer.setClaimAuto("");
            return;
        }
        
        // WorldGuard regions that do not allow claims
        if (instance.getSettings().getBooleanSetting("worldguard") && !instance.getWorldGuard().checkFlagClaimInChunk(chunk)) {
            player.sendMessage(instance.getLanguage().getMessage("worldguard-cannot-claim-in-region"));
            return;
        }
        
    	Claim claim = cPlayer.getTargetClaimChunk();
    	if(claim == null) return;
        if(checkIfClaimExists(chunk)) {
        	Claim claim_target = getClaim(chunk);
        	if(claim_target.getUUID().equals(player.getUniqueId())) {
        		if(claim_target.equals(claim)) {
        			player.sendMessage(instance.getLanguage().getMessage("add-chunk-already-in-claim")
        					.replace("%claim-name%", claim.getName()));
        		} else {
        			player.sendMessage(instance.getLanguage().getMessage("add-chunk-already-owner")
        					.replace("%claim-name%", claim.getName())
        					.replace("%claim-name-1%", claim_target.getName()));
        		}
        	} else {
        		player.sendMessage(instance.getLanguage().getMessage("add-chunk-not-owner"));
        	}
        	return;
        }
        Set<Chunk> chunks = new HashSet<>(claim.getChunks());
        if(!cPlayer.canClaimTotalWithNumber(countPlayerChunks(player.getUniqueId())+1)) {
        	player.sendMessage(instance.getLanguage().getMessage("cant-claim-with-so-many-chunks"));
        	return;
        }
        if(!cPlayer.canClaimWithNumber(chunks.size()+1)) {
        	player.sendMessage(instance.getLanguage().getMessage("cant-claim-with-so-many-chunks"));
        	return;
        }
        chunks.add(chunk);
        if(!areChunksInSameWorld(chunks)) {
        	player.sendMessage(instance.getLanguage().getMessage("chunks-must-be-from-same-world"));
        	return;
        }
        chunks.remove(chunk);
        if(!isAnyChunkAdjacent(chunks, chunk)) {
        	player.sendMessage(instance.getLanguage().getMessage("one-chunk-must-be-adjacent"));
        	return;
        }
        
        // Check if there is chunk near
        if(!isAreaClaimFreeSync(chunk, cPlayer.getClaimDistance(), player.getUniqueId())) {
        	player.sendMessage(instance.getLanguage().getMessage("cannot-claim-because-claim-near"));
        	return;
        }
        
        // Check if the player can pay
        double price = 0;
        if (instance.getSettings().getBooleanSetting("economy") && instance.getSettings().getBooleanSetting("chunk-cost")) {
            price = instance.getSettings().getBooleanSetting("chunk-cost-multiplier") ? cPlayer.getChunkMultipliedCost(chunks.size()) : cPlayer.getChunkCost();
            double balance = instance.getVault().getPlayerBalance(player);
            if (balance < price) {
            	player.sendMessage(instance.getLanguage().getMessage("buy-but-not-enough-money-claim").replace("%missing-price%", formatMoney(price - balance)).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
                return;
            }
        }
        
        // Add the chunk
        buyAndAddChunk(player, claim, chunk, price);
    }

    /**
     * Creates a new claim for the player.
     *
     * @param player the player creating the claim
     * @param chunkIn the chunk to claim
     */
    public CompletableFuture<Boolean> createClaim(Player player, Chunk chunkIn) {
    	Chunk chunk = toStored(chunkIn);
    	return claimTask(() -> {
            try {
	    		// Get data
		        String playerName = player.getName();
		        UUID playerId = player.getUniqueId();
		        CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);
		        Location location = player.getLocation();

		        // Create default values, name, loc, perms and Claim
		        String uuid = playerId.toString();
		        String description = instance.getLanguage().getMessage("default-description");
		        String locationString = getLocationString(location);
		        Map<String,LinkedHashMap<String, Boolean>> perms = new HashMap<>(instance.getSettings().getDefaultValues());
		        Claim newClaim;
		        synchronized (claimWriteLock) {
		        	// Checked again where it is written: of two players claiming this chunk at once, the second is
		        	// refused here (and given back what they paid by the caller) instead of overwriting the first.
		        	if (listClaims.containsKey(chunk)) return false;
			        int id = findFreeId(playerId);
			        String claimName = "claim-" + String.valueOf(id);
			        newClaim = new Claim(playerId, new CustomSet<>(Set.of(chunk)), playerName, new CustomSet<>(Set.of(playerId)), location, claimName, description, new HashMap<>(perms), false, 0, new CustomSet<>(),id);

			        // The database first: a claim that could not be written is never shown as made.
			        if (!insertClaimIntoDatabase(id, uuid, playerName, claimName, description, chunk, locationString)) return false;

			        // Add claim to claims list and player claims list
			        listClaims.put(chunk, newClaim);
			        playerClaims.computeIfAbsent(player.getUniqueId(), k -> new CustomSet<>()).add(newClaim);
		        }

		        // Update player claims count
		        if (cPlayer != null) cPlayer.setClaimsCount(cPlayer.getClaimsCount() + 1);

		        // Create bossbars and maps
		        if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().createClaimZone(newClaim);
		        if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().createClaimZone(newClaim);
		        if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().createClaimZone(newClaim);
		        keepChunksLoaded(Set.of(chunk));
		        instance.executeSync(() -> instance.getBossBars().activateBossBar(chunk));
		        getMapAutoForChunks(Set.of(chunk));
                updateWeatherChunk(newClaim);
                updateFlyChunk(newClaim);

                // Call event
                ClaimCreateEvent event = new ClaimCreateEvent(newClaim);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));
		        return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to create claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
    	});
    }

    /**
     * Handles the case where a claim conflict occurs when creating a claim.
     *
     * @param player the player attempting to create the claim
     * @param chunk  the chunk to claim
     */
    public void handleClaimConflict(Player player, Chunk chunk) {
        Claim claim = listClaims.get(chunk);
        String owner = claim.getOwner();
        if (owner.equals("*")) {
            player.sendMessage(instance.getLanguage().getMessage("create-error-protected-area"));
        } else if (claim.getUUID().equals(player.getUniqueId())) {
            player.sendMessage(instance.getLanguage().getMessage("create-already-yours"));
        } else {
            player.sendMessage(instance.getLanguage().getMessage("create-already-claim").replace("%player%", owner));
        }
    }

    /**
     * Gets the location string for the specified location.
     *
     * @param location the location to get the string for
     * @return the location string
     */
    private String getLocationString(Location location) {
        return String.format("%s;%s;%s;%s;%s", location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
    }

    /**
     * Creates a new protected area (admin claim).
     *
     * @param player the player creating the claim
     * @param chunk  the chunk to claim
     */
    public CompletableFuture<Boolean> createAdminClaim(Player player, Chunk chunk) {
    	return claimTask(() -> {
            try {
		        // Create default values, name, loc, perms and Claim
		        String uuid = SERVER_UUID.toString();
		        String description = instance.getLanguage().getMessage("default-description");
		        Location location = player.getLocation();
		        String locationString = getLocationString(location);
		        Map<String,LinkedHashMap<String, Boolean>> perms = new HashMap<>(instance.getSettings().getDefaultValues());
		        Claim newClaim;
		        synchronized (claimWriteLock) {
		        	// Checked again where it is written: two claims never share a chunk.
		        	if (listClaims.containsKey(chunk)) return false;
			        int id = findFreeIdProtectedArea();
			        String claimName = "admin-" + String.valueOf(id);
			        newClaim = new Claim(SERVER_UUID, new CustomSet<>(Set.of(chunk)), "*", new CustomSet<>(), location, claimName, description, new HashMap<>(perms), false, 0, new CustomSet<>(),id);

			        // The database first: a claim that could not be written is never shown as made.
			        if (!insertClaimIntoDatabase(id, uuid, "*", claimName, description, chunk, locationString)) return false;

			        // Add claim to claims list and protected areas list ("*" in playerClaims)
			        listClaims.put(chunk, newClaim);
			        playerClaims.computeIfAbsent(SERVER_UUID, k -> new CustomSet<>()).add(newClaim);
		        }

		        // Create bossbars and maps
		        if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().createClaimZone(newClaim);
		        if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().createClaimZone(newClaim);
		        if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().createClaimZone(newClaim);
		        keepChunksLoaded(Set.of(chunk));
		        instance.executeSync(() -> instance.getBossBars().activateBossBar(chunk));
		        getMapAutoForChunks(Set.of(chunk));
                updateWeatherChunk(newClaim);
                updateFlyChunk(newClaim);

                // Call event
                ClaimCreateEvent event = new ClaimCreateEvent(newClaim);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));
		        return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to create protected area: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
    	});
    }
    
    /**
     * Inserts a new claim into the database.
     *
     * @param id             the ID of the claim
     * @param uuid           the UUID of the player creating the claim
     * @param owner          the owner creating the claim
     * @param claimName      the name of the claim
     * @param description    the description of the claim
     * @param chunk          the chunk being claimed
     * @param locationString the location string of the claim
     */
    private boolean insertClaimIntoDatabase(int id, String uuid, String owner, String claimName, String description, Chunk chunk, String locationString) {
        try (Connection connection = instance.getDataSource().getConnection();
             PreparedStatement stmt = connection.prepareStatement(
                     "INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            stmt.setInt(1, id);
        	stmt.setString(2, uuid);
        	stmt.setString(3, owner);
            stmt.setString(4, claimName);
            stmt.setString(5, description);
            stmt.setString(6, serializeChunks(Set.of(chunk)));
            stmt.setString(7, chunk.getWorld().getName());
            stmt.setString(8, locationString);
            stmt.setString(9, owner.equals("*") ? "" : uuid);
            stmt.setString(10, instance.getSettings().getDefaultValuesCode("all"));
            stmt.setString(11, "");
            stmt.executeUpdate();
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return true;
        } catch (SQLException e) {
            instance.getLogger().severe("Failed to insert claim into database: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Creates multiple claims within a radius.
     *
     * @param player the player creating the claims
     * @param chunks the chunks to claim
     * @param radius the radius within which to claim chunks
     * @return true if the claims were created successfully, false otherwise
     */
    public CompletableFuture<Boolean> createClaimRadius(Player player, CustomSet<Chunk> chunks, int radius) {
    	return claimTask(() -> {
            try {
	            // Get data
	            String playerName = player.getName();
	            UUID playerId = player.getUniqueId();
	            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);
	
	            // Get uuid of the player
	            String uuid = player.getUniqueId().toString();

	            // Create default values, name, loc, perms and Claim
	            String description = instance.getLanguage().getMessage("default-description");
	            Location location = player.getLocation();
	            String locationString = getLocationString(location);
	            Map<String,LinkedHashMap<String, Boolean>> perms = new HashMap<>(instance.getSettings().getDefaultValues());
	            Claim newClaim;
	            synchronized (claimWriteLock) {
	            	// Checked again where they are written: two claims never share a chunk.
	            	for (Chunk c : chunks) {
	            		if (listClaims.containsKey(c)) return false;
	            	}
		            int id = findFreeId(playerId);
		            String claimName = "claim-" + id;
		            newClaim = new Claim(playerId, new CustomSet<>(chunks), playerName, new CustomSet<>(Set.of(playerId)), location, claimName, description, new HashMap<>(perms), false, 0, new CustomSet<>(), id);

		            // Update database, first: a claim that could not be written is never shown as made
		            try (Connection connection = instance.getDataSource().getConnection();
		                 PreparedStatement stmt = connection.prepareStatement(
		                         "INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
		                stmt.setInt(1, id);
		                stmt.setString(2, uuid);
		                stmt.setString(3, playerName);
		                stmt.setString(4, claimName);
		                stmt.setString(5, description);
		                stmt.setString(6, serializeChunks(chunks));
		                stmt.setString(7, location.getWorld().getName());
		                stmt.setString(8, locationString);
		                stmt.setString(9, uuid);
		                stmt.setString(10, instance.getSettings().getDefaultValuesCode("all"));
		                stmt.setString(11, "");
		                stmt.executeUpdate();
		            } catch (SQLException e) {
		                instance.getLogger().severe("Failed to insert radius claim into database: " + e.getMessage());
		                e.printStackTrace();
		                return false;
		            }

		            // Add the claim to claims list of the player
		            playerClaims.computeIfAbsent(player.getUniqueId(), k -> new CustomSet<>()).add(newClaim);
		            chunks.forEach(c -> listClaims.put(c, newClaim));
	            }

	            // Update their claims count
	            if (cPlayer != null) cPlayer.setClaimsCount(cPlayer.getClaimsCount() + 1);

	            // Create bossbars, maps
	            instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	            if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().createClaimZone(newClaim);
	            if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().createClaimZone(newClaim);
	            if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().createClaimZone(newClaim);
	            keepChunksLoaded(chunks);
	            getMapAutoForChunks(chunks);
                updateWeatherChunk(newClaim);
                updateFlyChunk(newClaim);

                // Call event
                ClaimCreateEvent event = new ClaimCreateEvent(newClaim);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));
                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to create radius claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Creates multiple protected areas (admin claims) within a radius.
     *
     * @param player the player creating the claims
     * @param chunks the chunks to claim
     * @param radius the radius within which to claim chunks
     * @return true if the claims were created successfully, false otherwise
     */
    public CompletableFuture<Boolean> createAdminClaimRadius(Player player, CustomSet<Chunk> chunks, int radius) {
    	return claimTask(() -> {
            try {
	    		// Get data
		        String playerName = "*";
		        
		        // Create default values, name, loc, perms and Claim
		        String description = instance.getLanguage().getMessage("default-description");
		        Location location = player.getLocation();
		        String locationString = getLocationString(location);
		        Map<String,LinkedHashMap<String, Boolean>> perms = new HashMap<>(instance.getSettings().getDefaultValues());
		        Claim newClaim;
		        synchronized (claimWriteLock) {
	            	// Checked again where they are written: two claims never share a chunk.
	            	for (Chunk c : chunks) {
	            		if (listClaims.containsKey(c)) return false;
	            	}
			        int id = findFreeIdProtectedArea();
			        String claimName = "admin-" + String.valueOf(id);
			        newClaim = new Claim(SERVER_UUID, new CustomSet<>(chunks), playerName, new CustomSet<>(), location, claimName, description, new HashMap<>(perms), false, 0, new CustomSet<>(),id);

			        // Update database, first: a claim that could not be written is never shown as made
		            try (Connection connection = instance.getDataSource().getConnection();
		                    PreparedStatement stmt = connection.prepareStatement(
		                    		"INSERT INTO scs_claims_1 (id_claim, owner_uuid, owner_name, claim_name, claim_description, chunks, world_name, location, members, permissions, bans) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
		                   stmt.setInt(1, id);
		            	   stmt.setString(2, SERVER_UUID.toString());
		            	   stmt.setString(3, "*");
		                   stmt.setString(4, claimName);
		                   stmt.setString(5, description);
		                   stmt.setString(6, serializeChunks(chunks));
		                   stmt.setString(7, location.getWorld().getName());
		                   stmt.setString(8, locationString);
		                   stmt.setString(9, "");
		                   stmt.setString(10, instance.getSettings().getDefaultValuesCode("all"));
		                   stmt.setString(11, "");
		                   stmt.executeUpdate();
		            } catch (SQLException e) {
		                instance.getLogger().severe("Failed to insert admin radius claim into database: " + e.getMessage());
		                e.printStackTrace();
		                return false;
		            }

			        // Add the claim to protected areas list
			        playerClaims.computeIfAbsent(SERVER_UUID, k -> new CustomSet<>()).add(newClaim);
			        chunks.forEach(c -> listClaims.put(c, newClaim));
		        }

		        // Create bossbars, maps
		        instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	            if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().createClaimZone(newClaim);
	            if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().createClaimZone(newClaim);
	            if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().createClaimZone(newClaim);
	            keepChunksLoaded(chunks);
	            getMapAutoForChunks(chunks);
                updateWeatherChunk(newClaim);
                updateFlyChunk(newClaim);

                // Call event
                ClaimCreateEvent event = new ClaimCreateEvent(newClaim);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));
                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to create admin radius claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Calculates the price for creating multiple claims.
     *
     * @param cPlayer  the player creating the claims
     * @param numClaims the number of claims being created
     * @return the total price for creating the claims
     */
    public double calculateClaimPrice(CPlayer cPlayer, int numClaims) {
        if (!instance.getSettings().getBooleanSetting("economy") || !instance.getSettings().getBooleanSetting("claim-cost")) {
            return 0;
        }
        return instance.getSettings().getBooleanSetting("claim-cost-multiplier") ? cPlayer.getRadiusMultipliedCost(numClaims) : cPlayer.getCost() * numClaims;
    }

    /**
     * Checks if a claim exists in the given chunk.
     *
     * @param chunk the chunk to check
     * @return true if a claim exists in the chunk, false otherwise
     */
    public boolean checkIfClaimExists(Chunk chunk) {
        return listClaims.containsKey(chunk);
    }

    /**
     * Checks if a claim exists at the given chunk coordinates, without loading the chunk (safe from any thread).
     *
     * @param worldName the world name
     * @param chunkX    the chunk X coordinate
     * @param chunkZ    the chunk Z coordinate
     * @return true if a claim exists there, false otherwise
     */
    public boolean checkIfClaimExists(String worldName, int chunkX, int chunkZ) {
        return listClaims.containsCoords(worldName, chunkX, chunkZ);
    }
    
    /**
     * Checks if a claim exists.
     *
     * @param claim the claim to check
     * @return true if a claim exists, false otherwise
     */
    public boolean checkIfClaimExists(Claim claim) {
        return listClaims.containsValue(claim);
    }

    /**
     * Checks if a permission is allowed for the given chunk.
     *
     * @param chunk the chunk to check
     * @param perm  the permission to check
     * @return true if the permission is allowed, false otherwise
     */
    public boolean canPermCheck(Chunk chunk, String perm, String role) {
        Claim claim = listClaims.get(chunk);
        return claim != null && claim.getPermission(perm, role == null ? "natural" : role.toLowerCase());
    }
    
    /**
     * Gets the owner of a claim by the chunk.
     *
     * @param chunk the chunk to get the owner from
     * @return the owner of the claim, or an empty string if no claim exists for the chunk
     */
    /**
     * Whether two chunks are both unclaimed, or claimed by the same owner (by account: a name can be someone else's
     * by now).
     *
     * @param a a chunk
     * @param b another chunk
     * @return true if they have the same owner
     */
    public boolean sameClaimOwner(Chunk a, Chunk b) {
        Claim ca = listClaims.get(a);
        Claim cb = listClaims.get(b);
        return java.util.Objects.equals(ca == null ? null : ca.getUUID(), cb == null ? null : cb.getUUID());
    }

    /**
     * Gets the owner's name of the claim at a chunk.
     *
     * @param chunk the chunk
     * @return the owner's name, or an empty string if the chunk is not claimed
     */
    public String getOwnerInClaim(Chunk chunk) {
        Claim claim = listClaims.get(chunk);
        return claim == null ? "" : claim.getOwner();
    }

    /**
     * Checks if a player is a member of a claim.
     *
     * @param claim  the claim to check
     * @param player the player to check
     * @return true if the player is a member of the claim, false otherwise
     */
    public boolean checkMembre(Claim claim, Player player) {
    	return claim == null ? false : claim.getMembers().contains(player.getUniqueId());
    }

    /**
     * Checks if a player name is a member of a claim.
     *
     * @param claim  the claim to check
     * @param targetName the name of the player to check
     * @return true if the player name is a member of the claim, false otherwise
     */
    public boolean checkMembre(Claim claim, String targetName) {
        return claim != null && claim.getMembers().stream()
                .map(member -> instance.getPlayerMain().getPlayerName(member))
                .anyMatch(playerName -> playerName != null && playerName.equalsIgnoreCase(targetName));
    }
    
    /**
     * Checks if a player is banned from a claim.
     *
     * @param claim  the claim to check
     * @param player the player to check
     * @return true if the player is banned from the claim, false otherwise
     */
    public boolean checkBan(Claim claim, Player player) {
    	return claim == null ? false : claim.getBans().contains(player.getUniqueId());
    }

    /**
     * Checks if a player name is banned from a claim.
     *
     * @param claim  the claim to check
     * @param targetName the name of the player to check
     * @return true if the player name is banned from the claim, false otherwise
     */
    public boolean checkBan(Claim claim, String targetName) {
        return claim != null && claim.getBans().stream()
            .map(ban -> instance.getPlayerMain().getPlayerName(ban))
            .anyMatch(playerName -> playerName != null && playerName.equalsIgnoreCase(targetName));
    }

    /**
     * Gets the real name of a player from claim members.
     *
     * @param claim      the claim to check
     * @param targetName the name of the player to check
     * @return the real name of the player, or the target name if not found
     */
    public String getRealNameFromClaimMembers(Claim claim, String targetName) {
        if (claim != null) {
            return claim.getMembers().stream()
                    .map(member -> instance.getPlayerMain().getPlayerName(member))
                    .filter(playerName -> playerName.equalsIgnoreCase(targetName))
                    .findFirst()
                    .orElse(targetName);
        }
        return targetName;
    }

    /**
     * Gets the real name of a player from claim bans.
     *
     * @param claim      the claim to check
     * @param targetName the name of the player to check
     * @return the real name of the player, or the target name if not found
     */
    public String getRealNameFromClaimBans(Claim claim, String targetName) {
        if (claim != null) {
            return claim.getBans().stream()
                    .map(ban -> instance.getPlayerMain().getPlayerName(ban))
                    .filter(playerName -> playerName.equalsIgnoreCase(targetName))
                    .findFirst()
                    .orElse(targetName);
        }
        return targetName;
    }

    /**
     * Converts a set of UUIDs to a single string where each UUID is separated by a semicolon.
     *
     * @param claim The claim containing the bans.
     * @return A string representation of the bans, or an empty string if there are no bans.
     */
    public String getBanString(Claim claim) {
        if (claim != null) {
            return claim.getBans().stream()
                    .map(UUID::toString)
                    .collect(Collectors.joining(";"));
        }
        return "";
    }
    
    /** UUIDs as the database keeps them, separated by semicolons. */
    private static String joinUUIDs(Set<UUID> ids) {
    	return ids.stream().map(UUID::toString).collect(Collectors.joining(";"));
    }

    /**
     * Converts a set of UUIDs to a single string where each UUID is separated by a semicolon.
     *
     * @param claim The claim containing the members.
     * @return A string representation of the members, or an empty string if there are no members.
     */
    public String getMemberString(Claim claim) {
        if (claim != null) {
            return claim.getMembers().stream()
                    .map(UUID::toString)
                    .collect(Collectors.joining(";"));
        }
        return "";
    }
    
    /**
     * The settings of a claim as the database keeps them: for each role, one character per setting, in the order of
     * the default values, which is the order the claims are read back in, whatever order the map holds them in.
     * A setting the map lacks is written with its default value.
     *
     * @param permissions The settings, by role
     * @return The settings string
     */
    private String serializePermissions(Map<String, LinkedHashMap<String, Boolean>> permissions) {
        return instance.getSettings().getDefaultValues().entrySet().stream()
                .map(role -> {
                    Map<String, Boolean> values = permissions.getOrDefault(role.getKey(), new LinkedHashMap<>());
                    return role.getKey() + ":" + role.getValue().entrySet().stream()
                            .map(setting -> values.getOrDefault(setting.getKey(), setting.getValue()) ? "1" : "0")
                            .collect(Collectors.joining());
                })
                .collect(Collectors.joining(";"));
    }
    
    /**
     * Updates a claim's permissions.
     *
     * @param claim       The claim to update the permissions for
     * @param permissionsMap The new permissions map structured as {role -> {permission -> value}}
     * @return CompletableFuture<Boolean> indicating success or failure
     */
    public CompletableFuture<Boolean> updatePermsBedrock(Claim claim, Map<String, LinkedHashMap<String, Boolean>> permissionsMap) {
        return claimTask(() -> {
            try {
            	// The form sends only the settings it showed, in its own order. They are merged into the claim's
            	// settings (the hidden ones keep their value), and the whole is written in the order the claims are
            	// read back in: written as sent, the settings were shifted after a restart (visitors could fly, not enter).
            	Map<String, LinkedHashMap<String, Boolean>> merged = new HashMap<>();
            	claim.getPermissions().forEach((role, perms) -> merged.put(role, new LinkedHashMap<>(perms)));
            	permissionsMap.forEach((role, perms) -> merged.computeIfAbsent(role, k -> new LinkedHashMap<>()).putAll(perms));
                claim.setPermissions(merged);

                // Check if permission is Weather, then update weather for players in the chunks
                // Check if permission is Fly, then update fly for players in the chunks
                boolean[] weatherFly = {false, false};
                permissionsMap.forEach((role, perms) -> {
                    perms.forEach((permission, value) -> {
                        if (permission.equalsIgnoreCase("Weather")) weatherFly[0] = true;
                        if (permission.equalsIgnoreCase("Fly")) weatherFly[1] = true;
                    });
                });
                if (weatherFly[0]) updateWeatherChunk(claim);
                if (weatherFly[1]) updateFlyChunk(claim);

                // Get the UUID of the owner directly from the claim
                String uuid = claim.getUUID().toString();

                // Build the perms string
                String permissionsString = serializePermissions(merged);

                // Update the database
                String updateQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE owner_uuid = ? AND claim_name = ?";
                try (Connection connection = instance.getDataSource().getConnection();
                     PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
                    preparedStatement.setString(1, permissionsString);
                    preparedStatement.setString(2, uuid);
                    preparedStatement.setString(3, claim.getName());
                    int rowsAffected = preparedStatement.executeUpdate();
                    if (rowsAffected == 0) {
                        instance.getLogger().warning("No rows affected when updating bedrock permissions for claim '" + claim.getName() + "' (owner_uuid: " + uuid + ")");
                    }
                    return rowsAffected > 0;
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to update bedrock permissions in database: " + e.getMessage());
                    e.printStackTrace();
                    return false;
                }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to update bedrock permissions: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Updates a claim's permission.
     *
     * @param claim        the claim to update the permission for
     * @param permission   the permission to update
     * @param value 	   the new value of the permission
     * @param role         the role for which the permission is updated
     * @return true if the permission was updated successfully, false otherwise
     */
    public CompletableFuture<Boolean> updatePerm(Claim claim, String permission, boolean value, String role) {
        return claimTask(() -> {
            try {
                // Get the current permissions map for the specified role
                String roleKey = (role == null ? "natural" : role.toLowerCase());
                LinkedHashMap<String, Boolean> currentPermissions = claim.getPermissions().get(roleKey);

                // Clone the current permissions map to avoid affecting other claims
                LinkedHashMap<String, Boolean> newPermissions = new LinkedHashMap<>(currentPermissions);
                newPermissions.put(permission, value);

                // The database first, from a copy: when it fails, the claim keeps its settings
                Map<String, LinkedHashMap<String, Boolean>> updated = new HashMap<>(claim.getPermissions());
                updated.put(roleKey, newPermissions);

                // Get the UUID of the owner directly from the claim
                String uuid = claim.getUUID().toString();

                // Build the perms string
                String permissions = serializePermissions(updated);

                // Update the database
                String updateQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE owner_uuid = ? AND claim_name = ?";
                try (Connection connection = instance.getDataSource().getConnection();
                     PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
                    preparedStatement.setString(1, permissions);
                    preparedStatement.setString(2, uuid);
                    preparedStatement.setString(3, claim.getName());
                    int rowsAffected = preparedStatement.executeUpdate();
                    if (rowsAffected == 0) {
                        instance.getLogger().warning("No rows affected when updating permission for claim '" + claim.getName() + "' (owner_uuid: " + uuid + ")");
                        return false;
                    }
                    // Then the claim in use, and what the setting changes for the players in it
                    claim.getPermissions().put(roleKey, newPermissions);
                    if (permission.equals("Weather")) updateWeatherChunk(claim);
                    if (permission.equals("Fly")) updateFlyChunk(claim);
                    return true;
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to update claim permission in database: " + e.getMessage());
                    e.printStackTrace();
                    return false;
                }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to update claim permission: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to apply current settings to all owner's claims.
     *
     * @param owner the owner whose claims will be updated
     * @param claim the claim from which to apply settings to all player's claims
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> applyAllSettings(Claim claim) {
    	return claimTask(() -> {
            try {
            	// Get data
            	UUID uuid = claim.getUUID();
            	
	        	// Update perms
	            Map<String,LinkedHashMap<String, Boolean>> perms = new HashMap<>(claim.getPermissions());
	        	
	        	// Build the perms string
		        String permissions = serializePermissions(perms);
	            
	            // The database first (one statement for all the owner's claims), then the claims in use
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE owner_uuid = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, permissions);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.executeUpdate();
	                }
	                ownerClaimsCopy(uuid).forEach(c -> {
	                	c.setPermissions(new HashMap<>(perms));
	                    updateWeatherChunk(c);
	                    updateFlyChunk(c);
	                });
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to apply settings to all claims in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to apply settings to all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to ban a player from a claim.
     *
     * @param claim the claim representing the claim
     * @param name the name of the player to be banned
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> addClaimBan(Claim claim, String name) {
    	return claimTask(() -> {
            try {
	        	// Get data
	        	String claimName = claim.getName();
	        	UUID uuid = claim.getUUID();
	        	
	        	// Add banned and remove member
	        	UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	        	if (targetUUID == null) return false;
	        	
	        	// The database first, from copies: when it fails, the claim stays as it was
	        	Set<UUID> bans = new HashSet<>(claim.getBans());
	        	bans.add(targetUUID);
	        	Set<UUID> members = new HashSet<>(claim.getMembers());
	        	members.remove(targetUUID);
		        String banString = joinUUIDs(bans);
		        String memberString = joinUUIDs(members);
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET bans = ?, members = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, banString);
	                    preparedStatement.setString(2, memberString);
	                    preparedStatement.setString(3, uuid.toString());
	                    preparedStatement.setString(4, claimName);
	                    preparedStatement.executeUpdate();
	                }
	                claim.addBan(targetUUID);
	                claim.removeMember(targetUUID);
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to add claim ban in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to add claim ban: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to unban a player from a claim
     *
     * @param claim the claim representing the claim
     * @param name the name of the player to be unbanned
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> removeClaimBan(Claim claim, String name) {
    	return claimTask(() -> {
            try {
	        	// Get data
	        	String claimName = claim.getName();
	        	UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	        	UUID uuid = claim.getUUID();
	        	
	        	if (targetUUID == null) return false;
	        	
	            // The database first, from a copy: when it fails, the claim stays as it was
	            Set<UUID> bans = new HashSet<>(claim.getBans());
	            bans.remove(targetUUID);
	            String banString = joinUUIDs(bans);
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET bans = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, banString);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claimName);
	                    preparedStatement.executeUpdate();
	                }
	                claim.removeBan(targetUUID);
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to remove claim ban in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove claim ban: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to ban a member from all player's claims.
     *
     * @param owner the owner of the claims
     * @param name the name of the member to be banned
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> addAllClaimBan(String owner, String name) {
    	return claimTask(() -> {
            try {
            	
	            // Get uuid of the owner and target
            	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);
            	String uuid_string = uuid.toString();
	            UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	            if (targetUUID == null) return false;
	            
	            // The database first, every claim in one transaction, from copies: when it fails, no claim changes
	            List<Claim> claims = ownerClaimsCopy(uuid);
	            try {
	                updateEachInOneTransaction("UPDATE scs_claims_1 SET bans = ?, members = ? WHERE owner_uuid = ? AND claim_name = ?", claims, (preparedStatement, claim) -> {
	                    Set<UUID> bans = new HashSet<>(claim.getBans());
	                    bans.add(targetUUID);
	                    Set<UUID> members = new HashSet<>(claim.getMembers());
	                    members.remove(targetUUID);
	                    preparedStatement.setString(1, joinUUIDs(bans));
	                    preparedStatement.setString(2, joinUUIDs(members));
	                    preparedStatement.setString(3, uuid_string);
	                    preparedStatement.setString(4, claim.getName());
	                });
	                // Then the claims in use: banned, and no longer a member
	                claims.forEach(claim -> {
	                	claim.addBan(targetUUID);
	                	claim.removeMember(targetUUID);
	                });
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to add ban to all claims in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to add ban to all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to unban a player from all owner's claims.
     *
     * @param owner the owner of the claims
     * @param name the name of the player to be unbanned
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> removeAllClaimBan(String owner, String name) {
    	return claimTask(() -> {
            try {
            	
	            // Get uuid of the owner and target
            	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);
            	String uuid_string = uuid.toString();
	            UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	            if (targetUUID == null) return false;

	            // The database first, every claim in one transaction, from copies: when it fails, no claim changes
	            List<Claim> claims = ownerClaimsCopy(uuid);
	            try {
	                updateEachInOneTransaction("UPDATE scs_claims_1 SET bans = ? WHERE owner_uuid = ? AND claim_name = ?", claims, (preparedStatement, claim) -> {
	                    Set<UUID> bans = new HashSet<>(claim.getBans());
	                    bans.remove(targetUUID);
	                    preparedStatement.setString(1, joinUUIDs(bans));
	                    preparedStatement.setString(2, uuid_string);
	                    preparedStatement.setString(3, claim.getName());
	                });
	                claims.forEach(claim -> claim.removeBan(targetUUID));
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to remove ban from all claims in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove ban from all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to add a member to a claim.
     *
     * @param claim the claim
     * @param name the name of the member to be added
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> addClaimMember(Claim claim, String name) {
    	return claimTask(() -> {
            try {
            	
            	// Get data
            	UUID uuid = claim.getUUID();
            	UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
            	
	        	if (targetUUID == null) return false;
	        	
	            // The database first, from a copy: when it fails, the claim stays as it was
	            Set<UUID> members = new HashSet<>(claim.getMembers());
	            members.add(targetUUID);
	            String membersString = joinUUIDs(members);
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET members = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, membersString);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                claim.addMember(targetUUID);
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to add claim member in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
	        } catch (Exception e) {
	            instance.getLogger().severe("Failed to add claim member: " + e.getMessage());
	            e.printStackTrace();
	            return false;
	        }
        });
    }

    /**
     * Method to add a member to all owner's claims.
     *
     * @param owner the owner of the claims
     * @param name the name of the member to be added
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> addAllClaimsMember(String owner, String name) {
        return claimTask(() -> {
            try {
	            
	            // Get uuid of the owner and target
            	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);
            	String uuid_string = uuid.toString();
	            UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	            if (targetUUID == null) return false;
	            
	            // The database first, every claim in one transaction, from copies: when it fails, no claim changes
	            List<Claim> claims = ownerClaimsCopy(uuid);
	            try {
	                updateEachInOneTransaction("UPDATE scs_claims_1 SET members = ? WHERE owner_uuid = ? AND claim_name = ?", claims, (preparedStatement, claim) -> {
	                    Set<UUID> members = new HashSet<>(claim.getMembers());
	                    members.add(targetUUID);
	                    preparedStatement.setString(1, joinUUIDs(members));
	                    preparedStatement.setString(2, uuid_string);
	                    preparedStatement.setString(3, claim.getName());
	                });
	                claims.forEach(claim -> claim.addMember(targetUUID));
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to add member to all claims in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to add member to all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to remove a member from a claim.
     *
     * @param claim the claim
     * @param name the name of the member to be removed
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> removeClaimMember(Claim claim, String name) {
        return claimTask(() -> {
            try {
            	// Get data
            	UUID uuid = claim.getUUID();
            	UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
            	
	        	if (targetUUID == null) return false;
	        	
	            // The database first, from a copy: when it fails, the claim stays as it was
	            Set<UUID> members = new HashSet<>(claim.getMembers());
	            members.remove(targetUUID);
	            String membersString = joinUUIDs(members);
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET Members = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, membersString);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                claim.removeMember(targetUUID);
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to remove claim member in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove claim member: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to remove a member from all owner's claims.
     *
     * @param owner the owner of the claims
     * @param name the name of the member to be removed
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> removeAllClaimsMember(String owner, String name) {
        return claimTask(() -> {
            try {

	            // Get uuid of the owner and target
            	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);
            	String uuid_string = uuid.toString();
	            UUID targetUUID = instance.getPlayerMain().getPlayerUUID(name);
	            if (targetUUID == null) return false;
	            
	            // The database first, every claim in one transaction, from copies: when it fails, no claim changes
	            List<Claim> claims = ownerClaimsCopy(uuid);
	            try {
	                updateEachInOneTransaction("UPDATE scs_claims_1 SET Members = ? WHERE owner_uuid = ? AND claim_name = ?", claims, (preparedStatement, claim) -> {
	                    Set<UUID> members = new HashSet<>(claim.getMembers());
	                    members.remove(targetUUID);
	                    preparedStatement.setString(1, joinUUIDs(members));
	                    preparedStatement.setString(2, uuid_string);
	                    preparedStatement.setString(3, claim.getName());
	                });
	                claims.forEach(claim -> claim.removeMember(targetUUID));
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to remove member from all claims in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove member from all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to change a claim's name.
     *
     * @param claim the claim
     * @param name the new name for the claim
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> setClaimName(Claim claim, String name) {
        return claimTask(() -> {
            try {
            	
	        	// Get data and update name
            	UUID uuid = claim.getUUID();
	            String old_name = claim.getName();
	            claim.setName(name);
	            
	            // Update name on bossbars and maps
	        	Set<Chunk> chunks = claim.getChunks();
	            instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	            getMapAutoForChunks(chunks);
	        	if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().updateName(claim);
	        	if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().updateName(claim);
	        	if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().updateName(claim);
	        	
	        	// Update database
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET claim_name = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, name);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, old_name);
	                    preparedStatement.executeUpdate();
	                }
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to set claim name in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set claim name: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to change the claim's spawn location.
     *
     * @param claim the claim representing the claim
     * @param loc the new location for the claim's spawn
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> setClaimLocation(Claim claim, Location loc) {
        return claimTask(() -> {
            try {
            	
	        	// Get data and update loc
            	UUID uuid = claim.getUUID();
	        	claim.setLocation(loc);
	        	
	        	// Update database
	            String loc_string = String.valueOf(loc.getX()) + ";" + String.valueOf(loc.getY()) + ";" + String.valueOf(loc.getZ()) + ";" + String.valueOf(loc.getYaw()) + ";" + String.valueOf(loc.getPitch());
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET Location = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, loc_string);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to set claim location in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set claim location: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to delete a claim.
     *
     * @param claim the claim representing the claim to be deleted
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> deleteClaim(Claim claim) {
        return claimTask(() -> {
            try {
            	UUID uuid;
            	Set<Chunk> chunks;
            	synchronized (claimWriteLock) {
	            	// A claim being bought right now stays: unclaimed meanwhile, the buyer's money would be taken for
	            	// nothing, or the claim deleted under its new owner.
	            	if (salesInProgress.contains(claim)) return false;
	            	
		        	// Get data
	            	uuid = claim.getUUID();
	            	
	            	// Only a claim still in use: a stale caller (an old menu, a second click) deleted nothing in
	            	// the database but threw on the owner's list, or deleted a claim that changed hands since.
	            	CustomSet<Claim> ownerClaims = playerClaims.get(uuid);
	            	if (ownerClaims == null || !ownerClaims.contains(claim)) return false;
	            	
		            // Update database first: when it fails, the claim stays as it was
		            try (Connection connection = instance.getDataSource().getConnection()) {
		                String deleteQuery = "DELETE FROM scs_claims_1 WHERE owner_uuid = ? AND claim_name = ?";
		                try (PreparedStatement preparedStatement = connection.prepareStatement(deleteQuery)) {
		                    preparedStatement.setString(1, uuid.toString());
		                    preparedStatement.setString(2, claim.getName());
		                    preparedStatement.executeUpdate();
		                }
		            } catch (SQLException e) {
		                instance.getLogger().severe("Failed to delete claim from database: " + e.getMessage());
		                e.printStackTrace();
		                return false;
		            }
		            
		        	// Remove claim from owner's claims list
		            ownerClaims.remove(claim);
		            if (ownerClaims.isEmpty()) playerClaims.remove(uuid);
		            
		        	// Free all its chunks
		        	chunks = claim.getChunks();
		        	chunks.forEach(c -> listClaims.removeIfClaim(c, claim));
            	}
	        	instance.executeSync(() -> instance.getBossBars().deactivateBossBar(chunks));
	        	if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().deleteMarker(chunks);
	        	if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().deleteMarker(chunks);
	        	if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().deleteMarker(chunks);
                resetWeatherChunk(claim);
                resetFlyChunk(claim);
                getMapAutoForChunks(chunks);
	            
	            // Update player's claims count if its not a protected area
                if(!claim.getOwner().equals("*")) {
    	            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(uuid);
    	            if (cPlayer != null) cPlayer.setClaimsCount(cPlayer.getClaimsCount() - 1);
                }
	            
	            // Call event
                UnclaimEvent event = new UnclaimEvent(claim);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));
                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to delete claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to delete all owner's claims.
     *
     * @param owner the owner whose claims will be deleted
     * @return CompletableFuture<Boolean> indicating success or failure
     */
    public CompletableFuture<Boolean> deleteAllClaims(String owner) {
    	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);
    	if (uuid == null) return CompletableFuture.completedFuture(false);
    	return deleteAllClaims(uuid);
    }

    /**
     * Method to delete all claims of an owner, found by account.
     *
     * @param uuid the UUID of the owner whose claims will be deleted ({@link #SERVER_UUID} for the protected areas)
     * @return CompletableFuture<Boolean> indicating success or failure
     */
    public CompletableFuture<Boolean> deleteAllClaims(UUID uuid) {
        return claimTask(() -> {
            try {
                
	            // Update owner claims count
	            if(!uuid.equals(SERVER_UUID)) {
		            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(uuid);
		            if (cPlayer != null) cPlayer.setClaimsCount(0);
	            }

                // Delete all claims of target player, and remove him from data
	            CustomSet<Claim> claims = playerClaims.getOrDefault(uuid, new CustomSet<>());
                playerClaims.computeIfAbsent(uuid, k -> new CustomSet<>()).forEach(claim -> {
                    Set<Chunk> chunks = claim.getChunks();
                    instance.executeSync(() -> instance.getBossBars().deactivateBossBar(chunks));
                    if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().deleteMarker(chunks);
                    if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().deleteMarker(chunks);
                    if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().deleteMarker(chunks);
                    chunks.forEach(c -> listClaims.remove(c));
                    updateWeatherChunk(claim);
                    updateFlyChunk(claim);
                    getMapAutoForChunks(chunks);
                });
                playerClaims.remove(uuid);
                
	            // Call event
                UnclaimallEvent event = new UnclaimallEvent(claims);
                instance.executeSync(() -> Bukkit.getPluginManager().callEvent(event));

                // Update database
                try (Connection connection = instance.getDataSource().getConnection()) {
                    String deleteQuery = "DELETE FROM scs_claims_1 WHERE owner_uuid = ?";
                    try (PreparedStatement preparedStatement = connection.prepareStatement(deleteQuery)) {
                        preparedStatement.setString(1, uuid.toString());
                        preparedStatement.executeUpdate();
                    }
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to delete all claims from database: " + e.getMessage());
                    e.printStackTrace();
                    return false;
                }

                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to delete all claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to change claim's description.
     *
     * @param claim the claim
     * @param description the new description for the claim
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> setClaimDescription(Claim claim, String description) {
        return claimTask(() -> {
            try {
            	// Get data
            	UUID uuid = claim.getUUID();
            	
            	// Update description
	        	claim.setDescription(description);
	        	
	        	// Update database
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET claim_description = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, description);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to set claim description in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set claim description: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to put a claim on sale.
     *
     * @param claim the claim
     * @param price the sale price of the claim
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> setChunkSale(Claim claim, long price) {
        return claimTask(() -> {
            try {
            	// Get data
            	UUID uuid = claim.getUUID();
            	
            	// Update sale and price
	            claim.setSale(true);
	            claim.setPrice(price);
	            
	            // Update database
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET for_sale = true, sale_price = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, String.valueOf(price));
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to set claim sale in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set claim sale: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to remove a claim from sales.
     *
     * @param claim the claim
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> delChunkSale(Claim claim) {
        return claimTask(() -> {
            try {
            	// Get data
            	UUID uuid = claim.getUUID();
            	
            	// Update sale and price
	            claim.setSale(false);
	            claim.setPrice(0);
	            
	            // Update database
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET for_sale = false, sale_price = 0 WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, uuid.toString());
	                    preparedStatement.setString(2, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to remove claim sale in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove claim sale: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to reset settings of player's claims
     * 
     * @param owner The target owner
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> resetAllOwnerClaimsSettings(String owner) {
        return claimTask(() -> {
            try {
            	// Get data
	        	String defaultValue = instance.getSettings().getDefaultValuesCode("all");
	        	Map<String,LinkedHashMap<String,Boolean>> perm = new HashMap<>(instance.getSettings().getDefaultValues());
	            
	            // Get uuid of the owner
	        	UUID uuid = owner.equals("*") ? SERVER_UUID : instance.getPlayerMain().getPlayerUUID(owner);

	            // The database first (one statement), then the claims in use
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE owner_uuid = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, defaultValue);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.executeUpdate();
	                }
	                ownerClaimsCopy(uuid).forEach(c -> {
	                	c.setPermissions(new HashMap<>(perm));
	                    updateWeatherChunk(c);
	                    updateFlyChunk(c);
	                });
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to reset all owner claims settings in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to reset all owner claims settings: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to reset settings of claim
     * 
     * @param claim The target claim
     * @param owner The target owner
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> resetClaimSettings(Claim claim) {
        return claimTask(() -> {
            try {
            	
            	// Get data
            	UUID uuid = claim.getUUID();
	        	String defaultValue = instance.getSettings().getDefaultValuesCode("all");
	        	Map<String,LinkedHashMap<String,Boolean>> perm = new HashMap<>(instance.getSettings().getDefaultValues());
	        	
	            // The database first, then the claim in use
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET Permissions = ? WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, defaultValue);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.setString(3, claim.getName());
	                    preparedStatement.executeUpdate();
	                }
	                claim.setPermissions(perm);
	                updateWeatherChunk(claim);
	                updateFlyChunk(claim);
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to reset claim settings in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to reset claim settings: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to reset all player claims settings
     * 
     * @return true if the operation was successful, false otherwise
     */
    public CompletableFuture<Boolean> resetAllPlayerClaimsSettings() {
        return claimTask(() -> {
            try {
	        	String defaultValue = instance.getSettings().getDefaultValuesCode("all");
	        	Map<String,LinkedHashMap<String,Boolean>> perm = new HashMap<>(instance.getSettings().getDefaultValues());
	            // The database first (one statement), then the claims in use
	            try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_claims_1 SET permissions = ? WHERE owner_uuid <> ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, defaultValue);
	                    preparedStatement.setString(2, SERVER_UUID.toString());
	                    preparedStatement.executeUpdate();
	                }
	                listClaims.values().forEach(c -> {
	                	if(!c.getUUID().equals(SERVER_UUID)) {
	                        c.setPermissions(new HashMap<>(perm));
	                        updateWeatherChunk(c);
	                        updateFlyChunk(c);
	                	}
	                });
	                return true;
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to reset all player claims settings in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }
            } catch (Exception e) {
                instance.getLogger().severe("Failed to reset all player claims settings: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * A player buys a claim that is for sale. The money comes first, on the buyer's own thread, the economy's answer
     * checked. Then the claim changes hands in the database only if the seller still owns it and it is still for
     * sale (exactly one row), else the buyer gets the money back. The seller is paid last, by account. One purchase
     * at a time per claim: a second buyer in the same moment is told it is not for sale.
     *
     * @param player the buyer
     * @param claim the claim
     * @param onBought what to do on the buyer's thread once the claim is theirs (may be null)
     */
    public void buyClaim(Player player, Claim claim, Runnable onBought) {
    	buyClaim(player, claim, claim.getPrice(), onBought);
    }

    /**
     * Copies the local database (storage.db) into the backups folder before something that cannot be undone (a
     * purge, a reset of every claim's settings), with SQLite's VACUUM INTO: a consistent copy, taken while the
     * plugin keeps working. The 20 newest copies are kept. On MySQL nothing is copied (the server's own backups are
     * the way there), and the answer is true.
     *
     * @param reason a short word for the file name ("purge", "reset-settings", "daily")
     * @return false if the copy was asked for and failed: the caller then does not go on
     */
    public boolean backupLocalDatabase(String reason) {
    	if (instance.getSettings().getBooleanSetting("database")) {
    		instance.getLogger().info("Before " + reason + ": the claims are in MySQL, no copy is made by the plugin.");
    		return true;
    	}
    	File dir = new File(instance.getDataFolder(), "backups");
    	if (!dir.isDirectory() && !dir.mkdirs()) {
    		instance.getLogger().severe("Could not create the backups folder: " + dir);
    		return false;
    	}
    	String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
    	File target = new File(dir, "storage-" + reason + "-" + stamp + ".db");
    	try (Connection connection = instance.getDataSource().getConnection(); Statement stmt = connection.createStatement()) {
    		stmt.executeUpdate("VACUUM INTO '" + target.getAbsolutePath().replace("'", "''") + "'");
    	} catch (SQLException e) {
    		instance.getLogger().severe("Could not copy the claims before " + reason + ": " + e.getMessage());
    		target.delete();
    		return false;
    	}
    	instance.getLogger().info("The claims were copied before " + reason + ": backups/" + target.getName());
    	File[] copies = dir.listFiles((d, n) -> n.startsWith("storage-") && n.endsWith(".db"));
    	if (copies != null && copies.length > 20) {
    		Arrays.sort(copies, Comparator.comparingLong(File::lastModified));
    		for (int k = 0; k < copies.length - 20; k++) copies[k].delete();
    	}
    	return true;
    }

    /**
     * A copy of the local database once a day at most, taken when the plugin starts (servers restart often): the
     * newest daily copy older than 20 hours, or none, means a new one.
     */
    public void dailyBackup() {
    	if (instance.getSettings().getBooleanSetting("database")) return;
    	File dir = new File(instance.getDataFolder(), "backups");
    	File[] daily = dir.listFiles((d, n) -> n.startsWith("storage-daily-") && n.endsWith(".db"));
    	long newest = 0;
    	if (daily != null) for (File f : daily) newest = Math.max(newest, f.lastModified());
    	if (System.currentTimeMillis() - newest < 20L * 3600 * 1000) return;
    	backupLocalDatabase("daily");
    }

    /** Commands waiting to be typed again to be confirmed, by who and what ("<sender>|<action>"), until when. */
    private final Map<String, Long> pendingRepeats = new ConcurrentHashMap<>();

    /**
     * The confirmation of a command that cannot be undone: the first time, the sender is told what it will do and to
     * type it again within 10 seconds; typed again in time, it goes on.
     *
     * @param sender who typed it
     * @param action what it does, with what it acts on (a claim, a command): another action is not confirmed by it
     * @param warning the message to send the first time (already filled)
     * @return true if the command was confirmed and goes on now
     */
    public boolean confirmByRepeat(CommandSender sender, String action, String warning) {
    	String key = (sender instanceof Player p ? p.getUniqueId().toString() : sender.getName()) + "|" + action;
    	long now = System.currentTimeMillis();
    	Long until = pendingRepeats.remove(key);
    	if (until != null && until >= now) return true;
    	pendingRepeats.entrySet().removeIf(e -> e.getValue() < now);
    	pendingRepeats.put(key, now + 10000);
    	sender.sendMessage(warning);
    	return false;
    }

    /** A purchase waiting for its confirmation: the claim and the price it was shown at. */
    private record PendingPurchase(Claim claim, long price, long expires) {}

    /** The purchases waiting for their confirmation, by buyer. */
    private final Map<UUID, PendingPurchase> pendingPurchases = new ConcurrentHashMap<>();

    /**
     * The confirmation step of a purchase: the first call shows the claim, its price and what the buyer gets, and
     * remembers that price; a second call for the same claim within 30 seconds answers that price, and the
     * purchase goes on at that price only.
     *
     * @param player the buyer
     * @param claim the claim
     * @param messageKey the message that asks for the confirmation
     * @return the price confirmed, or -1 if the confirmation was just asked for
     */
    public long confirmPurchase(Player player, Claim claim, String messageKey) {
    	long now = System.currentTimeMillis();
    	PendingPurchase pending = pendingPurchases.get(player.getUniqueId());
    	if (pending != null && pending.claim() == claim && pending.expires() >= now) {
    		pendingPurchases.remove(player.getUniqueId());
    		return pending.price();
    	}
    	long price = claim.getPrice();
    	pendingPurchases.put(player.getUniqueId(), new PendingPurchase(claim, price, now + 30000));
    	player.sendMessage(instance.getLanguage().getMessage(messageKey)
    			.replace("%name%", claim.getName())
    			.replace("%owner%", claim.getOwner().equals("*") ? "protected areas" : claim.getOwner())
    			.replace("%chunks%", getNumberSeparate(String.valueOf(claim.getChunks().size())))
    			.replace("%price%", getPrice(price))
    			.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
    	return -1;
    }

    /**
     * Forgets a player's purchase waiting for its confirmation (they left).
     *
     * @param playerId the player
     */
    public void forgetPendingPurchase(UUID playerId) {
    	pendingPurchases.remove(playerId);
    }

    /**
     * A player buys a claim that is for sale, at the price they were shown: if the seller changed it since, nothing
     * is bought. See {@link #buyClaim(Player, Claim, Runnable)}.
     *
     * @param player the buyer
     * @param claim the claim
     * @param shownPrice the price the buyer agreed to
     * @param onBought what to do on the buyer's thread once the claim is theirs (may be null)
     */
    public void buyClaim(Player player, Claim claim, long shownPrice, Runnable onBought) {
    	if (claim.getPrice() != shownPrice) {
    		player.sendMessage(instance.getLanguage().getMessage("buy-price-changed"));
    		return;
    	}
    	if (!salesInProgress.add(claim)) {
    		player.sendMessage(instance.getLanguage().getMessage("claim-is-not-in-sale"));
    		return;
    	}
    	UUID sellerId = claim.getUUID();
    	String sellerName = claim.getOwner();
    	String oldName = claim.getName();
    	int oldId = claim.getId();
    	long price = claim.getPrice();
    	UUID buyerId = player.getUniqueId();
    	String buyerName = player.getName();
    	instance.executeEntitySync(player, () -> {
    		// Still the same sale: the seller may have taken it off, changed its price, given, sold or unclaimed it.
    		if (!claim.getSale() || claim.getPrice() != price || !sellerId.equals(claim.getUUID())
    				|| !playerClaims.getOrDefault(sellerId, new CustomSet<>()).contains(claim)) {
    			salesInProgress.remove(claim);
    			player.sendMessage(instance.getLanguage().getMessage("claim-is-not-in-sale"));
    			return;
    		}
    		boolean taken;
    		try {
    			taken = instance.getVault().withdraw(player, price);
    		} catch (Throwable t) {
    			instance.getLogger().severe("The economy failed to take " + price + " from " + buyerName + ": " + t.getMessage());
    			taken = false;
    		}
    		if (!taken) {
    			salesInProgress.remove(claim);
    			player.sendMessage(instance.getLanguage().getMessage("buy-but-not-enough-money"));
    			return;
    		}
    		claimTask(() -> transferSoldClaim(claim, buyerId, buyerName, sellerId, oldName, oldId))
    			.whenComplete((done, ex) -> {
    				try {
    					String formattedPrice = getPrice(price);
    					if (ex != null || !Boolean.TRUE.equals(done)) {
    						// Not handed over (sold or unclaimed meanwhile, or the database failed): the money goes back.
    						if (ex != null) instance.getLogger().severe("Failed to sell claim '" + oldName + "': " + ex.getMessage());
    						refund(buyerId, buyerName, price, "The purchase of claim '" + oldName + "' of " + sellerName);
    						instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("buy-claim-refunded")
    								.replace("%price%", formattedPrice).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))));
    						return;
    					}
    					// The seller last, once the claim is the buyer's, by account (a name can be someone else's by now).
    					if (!SERVER_UUID.equals(sellerId)) {
    						instance.executeSync(() -> {
    							boolean paid;
    							try {
    								paid = instance.getVault().deposit(Bukkit.getOfflinePlayer(sellerId), price);
    							} catch (Throwable t) {
    								paid = false;
    							}
    							if (!paid) {
    								instance.getLogger().severe("The sale of claim '" + oldName + "' could not pay its seller " + sellerName + " (" + sellerId + ") " + price + ": the economy refused the deposit.");
    							}
    						});
    					}
    					instance.executeEntitySync(player, () -> {
    						player.sendMessage(instance.getLanguage().getMessage("buy-claim-success").replace("%name%", oldName).replace("%price%", formattedPrice).replace("%owner%", sellerName.equalsIgnoreCase("*") ? "protected areas" : sellerName).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol")));
    						// A name the buyer already had: they are told the one it took.
    						String newName = claim.getName();
    						if (!ClaimNames.isNumbered(oldName) && !oldName.equals(newName)) {
    							player.sendMessage(instance.getLanguage().getMessage("buy-claim-renamed").replace("%old-name%", oldName).replace("%name%", newName));
    						}
    						if (onBought != null) onBought.run();
    					});
    					if (!SERVER_UUID.equals(sellerId)) {
    						Player target = Bukkit.getPlayer(sellerId);
    						if (target != null && target.isOnline()) {
    							instance.executeEntitySync(target, () -> target.sendMessage(instance.getLanguage().getMessage("claim-was-sold").replace("%name%", oldName).replace("%buyer%", buyerName).replace("%price%", formattedPrice).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))));
    						}
    					}
    				} finally {
    					salesInProgress.remove(claim);
    				}
    			});
    	}, () -> salesInProgress.remove(claim));
    }
    
    /**
     * Hands a sold claim over to its buyer: in the database first, and only if the row still belongs to the seller
     * and is still for sale (exactly one row, rolled back otherwise); then in memory.
     *
     * @return true if the claim changed hands
     */
    private boolean transferSoldClaim(Claim claim, UUID buyerId, String buyerName, UUID sellerId, String oldName, int oldId) {
    	Set<Chunk> chunks;
    	synchronized (claimWriteLock) {
    		// The bought claim keeps its name; the buyer's next free one ("name-2"...) when they already have one of it
    		int id = findFreeId(buyerId);
    		String new_name = ClaimNames.forNewOwner(oldName, id, name -> checkName(buyerId, name));
    		
    		// A sold claim is handed over clean: the buyer is its only member, nobody is banned, and its settings are
    		// the default ones. Kept, the seller's members (a second account of the seller, say) still had access, and
    		// the settings the seller opened stayed open.
    		CustomSet<UUID> members = new CustomSet<>();
    		members.add(buyerId);
    		String members_string = buyerId.toString();
    		String defaultPermissions = instance.getSettings().getDefaultValuesCode("all");

    		// Update database
    		try (Connection connection = instance.getDataSource().getConnection()) {
    			connection.setAutoCommit(false);
    			try (PreparedStatement preparedStatement = connection.prepareStatement(
    					"UPDATE scs_claims_1 SET id_claim = ?, owner_uuid = ?, owner_name = ?, members = ?, claim_name = ?, for_sale = 0, sale_price = 0, bans = '', permissions = ? WHERE owner_uuid = ? AND id_claim = ? AND claim_name = ? AND for_sale <> 0")) {
    				preparedStatement.setInt(1, id);
    				preparedStatement.setString(2, buyerId.toString());
    				preparedStatement.setString(3, buyerName);
    				preparedStatement.setString(4, members_string);
    				preparedStatement.setString(5, new_name);
    				preparedStatement.setString(6, defaultPermissions);
    				preparedStatement.setString(7, sellerId.toString());
    				preparedStatement.setInt(8, oldId);
    				preparedStatement.setString(9, oldName);
    				int rows = preparedStatement.executeUpdate();
    				if (rows != 1) {
    					connection.rollback();
    					if (rows > 1) instance.getLogger().severe("The sale of claim '" + oldName + "' of " + sellerId + " found " + rows + " rows: nothing was changed.");
    					return false;
    				}
    				connection.commit();
    			} catch (SQLException e) {
    				connection.rollback();
    				throw e;
    			} finally {
    				connection.setAutoCommit(true);
    			}
    		} catch (SQLException e) {
    			instance.getLogger().severe("Failed to sell claim in database: " + e.getMessage());
    			e.printStackTrace();
    			return false;
    		}
    		
    		// Delete old owner claim
    		CustomSet<Claim> sellerClaims = playerClaims.get(sellerId);
    		if (sellerClaims != null) {
    			sellerClaims.remove(claim);
    			if (sellerClaims.isEmpty()) playerClaims.remove(sellerId);
    		}
    		
    		// The claim is the buyer's now, no longer for sale
    		claim.setOwner(buyerName);
    		claim.setName(new_name);
    		claim.setId(id);
    		claim.setUUID(buyerId);
    		claim.setMembers(members);
    		claim.setBans(new CustomSet<>());
    		claim.setPermissions(copyDefaultPermissions());
    		claim.setSale(false);
    		claim.setPrice(0);
    		playerClaims.computeIfAbsent(buyerId, k -> new CustomSet<>()).add(claim);
    		chunks = claim.getChunks();
    	}
    	// The default settings may differ on weather and fly from the seller's.
    	updateWeatherChunk(claim);
    	updateFlyChunk(claim);
    	
    	// Update the claims count of both sides
    	if (!SERVER_UUID.equals(sellerId)) {
    		CPlayer cOwner = instance.getPlayerMain().getCPlayer(sellerId);
    		if (cOwner != null) cOwner.setClaimsCount(cOwner.getClaimsCount() - 1);
    	}
    	CPlayer cTarget = instance.getPlayerMain().getCPlayer(buyerId);
    	if (cTarget != null) cTarget.setClaimsCount(cTarget.getClaimsCount() + 1);
    	
    	// Update the bossbars, and maps
    	instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
    	getMapAutoForChunks(chunks);
    	if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().updateName(claim);
    	if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().updateName(claim);
    	if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().updateName(claim);
    	return true;
    }

    /**
     * Method to change the owner of a claim.
     *
     * @param sender the player sending the request
     * @param playerName the name of the new owner
     * @param claim the claim
     * @param msg whether to send a message to the sender
     */
    public CompletableFuture<Boolean> setOwner(String playerName, Claim claim) {
        return claimTask(() -> {
            try {
	            UUID uuidNewOwner = instance.getPlayerMain().getPlayerUUID(playerName);
	            if (uuidNewOwner == null) return false;
	            String uuid_new_owner = uuidNewOwner.toString();
	            UUID uuid;
	            Set<Chunk> chunks;
	            synchronized (claimWriteLock) {
		        	// Get data
		        	String old_name = claim.getName();
		            String owner = claim.getOwner();
		            uuid = owner.equals("*") ? SERVER_UUID : claim.getUUID();
		            
		            // Set the new name of the claim
		            int id = findFreeId(uuidNewOwner);
		            String new_name = "claim-" + String.valueOf(id);
		            
		            // Add the new owner to members if not member, and remove the old owner
		            CustomSet<UUID> members = new CustomSet<>(claim.getMembers());
		            members.add(uuidNewOwner);
		            members.remove(uuid);
		            String members_string = members.stream().map(UUID::toString).collect(Collectors.joining(";"));
		            
		            // Update database, first: a claim whose row is gone (sold or unclaimed meanwhile) is left as it is
		            try (Connection connection = instance.getDataSource().getConnection()) {
		                String updateQuery = "UPDATE scs_claims_1 SET id_claim = ?, owner_uuid = ?, owner_name = ?, members = ?, claim_name = ?, for_sale = false, sale_price = 0 WHERE owner_uuid = ? AND claim_name = ?";
		                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
		                	preparedStatement.setInt(1, id);
		                    preparedStatement.setString(2, uuid_new_owner);
		                    preparedStatement.setString(3, playerName);
		                    preparedStatement.setString(4, members_string);
		                    preparedStatement.setString(5, new_name);
		                    preparedStatement.setString(6, uuid.toString());
		                    preparedStatement.setString(7, old_name);
		                    if (preparedStatement.executeUpdate() == 0) return false;
		                }
		            } catch (SQLException e) {
		                instance.getLogger().severe("Failed to set claim owner in database: " + e.getMessage());
		                e.printStackTrace();
		                return false;
		            }
		            
		            // Delete old owner claim
		            CustomSet<Claim> oldClaims = playerClaims.get(uuid);
		            if (oldClaims != null) {
		            	oldClaims.remove(claim);
		            	if (oldClaims.isEmpty()) playerClaims.remove(uuid);
		            }
		            
		            // Set the new owner to him, with the new name, id and uuid
		            claim.setOwner(playerName);
		            claim.setName(new_name);
		            claim.setId(id);
		            claim.setUUID(uuidNewOwner);
		            claim.setMembers(members);
		            // The database closed the sale: so does the claim (it could be bought at the old price until a restart).
		            claim.setSale(false);
		            claim.setPrice(0);
		            
		            // Add the claim to the new owner
		            playerClaims.computeIfAbsent(uuidNewOwner, k -> new CustomSet<>()).add(claim);
		            chunks = claim.getChunks();
	            }
	            
	            // Update the claims count of the old owner and the new one, if online
	            if (!uuid.equals(SERVER_UUID)) {
	            	CPlayer cOwner = instance.getPlayerMain().getCPlayer(uuid);
	            	if (cOwner != null) cOwner.setClaimsCount(cOwner.getClaimsCount() - 1);
	            }
	            CPlayer cTarget = instance.getPlayerMain().getCPlayer(uuidNewOwner);
	            if (cTarget != null) cTarget.setClaimsCount(cTarget.getClaimsCount() + 1);
	            
	            // Update the bossbars, and maps
	        	instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	        	getMapAutoForChunks(chunks);
	        	if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().updateName(claim);
	        	if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().updateName(claim);
	        	if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().updateName(claim);
	        	return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set claim owner: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Method to change the owner of a claim.
     *
     * @param sender the player sending the request
     * @param playerName the name of the new owner
     * @param claims the claims
     * @param owner The owner of the claims
     */
    public CompletableFuture<Boolean> setOwner(String newOwner, CustomSet<Claim> claims, String oldOwner) {
        return claimTask(() -> {
        	UUID uuidNewOwner = instance.getPlayerMain().getPlayerUUID(newOwner);
        	if (uuidNewOwner == null || claims.isEmpty()) return false;
        	UUID uuid_real;
        	List<Claim> moved = new ArrayList<>();
        	try {
	          // The new numbers and names are taken while no other claim is made or changes hands.
	          synchronized (claimWriteLock) {
	        	// The old owner by account, from the claims themselves (all of one owner); a name can be someone else's
	        	uuid_real = claims.iterator().next().getUUID();
	        	for (Claim claim : claims) {
	        		if (!uuid_real.equals(claim.getUUID())) return false;
	        	}
	        	if (uuid_real.equals(uuidNewOwner)) return false;
	        	CustomSet<Claim> oldClaims = playerClaims.get(uuid_real);
	        	if (oldClaims == null) return false;
	        	for (Claim claim : claims) {
	        		// Only the claims still the owner's and not being bought
	        		if (oldClaims.contains(claim) && !salesInProgress.contains(claim)) moved.add(claim);
	        	}
	        	if (moved.isEmpty()) return false;

	        	// What each claim becomes: a new number and name for the new owner, the new owner as member
	        	int firstId = findFreeId(uuidNewOwner);
	        	List<CustomSet<UUID>> newMembers = new ArrayList<>();
	        	for (Claim claim : moved) {
	        		CustomSet<UUID> members = new CustomSet<>(claim.getMembers());
	        		members.add(uuidNewOwner);
	        		members.remove(uuid_real);
	        		newMembers.add(members);
	        	}

	            // The database first, every row checked, in one transaction: on any error nothing changes
	            try (Connection connection = instance.getDataSource().getConnection()) {
	            	connection.setAutoCommit(false);
	                String updateQuery = "UPDATE scs_claims_1 SET id_claim = ?, owner_uuid = ?, owner_name = ?, members = ?, claim_name = ?, for_sale = false, sale_price = 0 WHERE owner_uuid = ? AND claim_name = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                	for (int i = 0; i < moved.size(); i++) {
	                		int id = firstId + i;
		                	preparedStatement.setInt(1, id);
		                	preparedStatement.setString(2, uuidNewOwner.toString());
		                    preparedStatement.setString(3, newOwner);
		                    preparedStatement.setString(4, newMembers.get(i).stream().map(UUID::toString).collect(Collectors.joining(";")));
		                    preparedStatement.setString(5, "claim-" + id);
		                    preparedStatement.setString(6, uuid_real.toString());
		                    preparedStatement.setString(7, moved.get(i).getName());
		                    if (preparedStatement.executeUpdate() != 1) {
		                    	connection.rollback();
		                    	instance.getLogger().severe("Giving the claims of " + uuid_real + " to " + newOwner + ": the claim '" + moved.get(i).getName() + "' was not found once in the database, nothing was changed.");
		                    	return false;
		                    }
	                	}
	                	connection.commit();
	                } catch (SQLException e) {
	                	connection.rollback();
	                	throw e;
	                } finally {
	                	connection.setAutoCommit(true);
	                }
	            } catch (SQLException e) {
	                instance.getLogger().severe("Failed to batch set owners in database: " + e.getMessage());
	                e.printStackTrace();
	                return false;
	            }

	            // Then the claims in use
	            CustomSet<Claim> newClaims = playerClaims.computeIfAbsent(uuidNewOwner, k -> new CustomSet<>());
	            for (int i = 0; i < moved.size(); i++) {
	            	Claim claim = moved.get(i);
	            	int id = firstId + i;
	            	claim.setOwner(newOwner);
	            	claim.setUUID(uuidNewOwner);
	            	claim.setId(id);
	            	claim.setName("claim-" + id);
	            	// The database closes the sale: so does the claim (it could be bought at the old price until a restart).
	            	claim.setSale(false);
	            	claim.setPrice(0);
	            	claim.setMembers(newMembers.get(i));
	            	oldClaims.remove(claim);
	            	newClaims.add(claim);
	            }
	            if (oldClaims.isEmpty()) playerClaims.remove(uuid_real);
	          }

	          // Claims counts, by account, of whoever is online
	          if (!SERVER_UUID.equals(uuid_real)) {
	        	  CPlayer cOwner = instance.getPlayerMain().getCPlayer(uuid_real);
	        	  if (cOwner != null) cOwner.setClaimsCount(cOwner.getClaimsCount() - moved.size());
	          }
	          CPlayer cTarget = instance.getPlayerMain().getCPlayer(uuidNewOwner);
	          if (cTarget != null) cTarget.setClaimsCount(cTarget.getClaimsCount() + moved.size());

	          // The bossbars, and maps
	          for (Claim claim : moved) {
	        	  Set<Chunk> chunks = claim.getChunks();
	        	  getMapAutoForChunks(chunks);
	        	  instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	        	  if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().updateName(claim);
	        	  if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().updateName(claim);
	        	  if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().updateName(claim);
	          }
	          return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to set owners: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Remove a chunk from a claim
     * 
     * @param claim The target claim
     * @param chunk_default The target chunk in string format (world;x;z)
     * @return true if the merge process was initiated successfully
     */
    public CompletableFuture<Boolean> removeClaimChunk(Claim claim, String chunk_default){
    	// The claim's own chunk with these coordinates: nothing is loaded (a chunk far away used to be, or generated),
    	// and coordinates that are not the claim's (a stale chunks menu) are refused instead of freeing someone's chunk.
    	String[] parts = chunk_default.split(";");
    	if (parts.length != 3) return CompletableFuture.completedFuture(false);
    	int X_;
    	int Z_;
    	try {
    		X_ = Integer.parseInt(parts[1]);
    		Z_ = Integer.parseInt(parts[2]);
    	} catch (NumberFormatException e) {
    		return CompletableFuture.completedFuture(false);
    	}
    	Chunk chunk = findClaimChunk(claim, parts[0], X_, Z_);
    	if (chunk == null) return CompletableFuture.completedFuture(false);
    	return removeClaimChunk(claim, chunk);
    }
    
    /**
     * The claim's own chunk at these coordinates.
     *
     * @param claim The claim
     * @param worldName The world name
     * @param x The chunk X coordinate
     * @param z The chunk Z coordinate
     * @return the chunk as the claim holds it, or null if the claim has none there
     */
    public Chunk findClaimChunk(Claim claim, String worldName, int x, int z) {
    	for (Chunk c : new ArrayList<>(claim.getChunks())) {
    		if (c.getX() == x && c.getZ() == z && c.getWorld().getName().equals(worldName)) return c;
    	}
    	return null;
    }
    
    /**
     * Writes a claim's chunks to the database.
     *
     * @param claim The claim
     * @param chunks Its chunks
     * @return true only if the claim's row was there to take them
     */
    private boolean writeChunks(Claim claim, Set<Chunk> chunks) {
        try (Connection connection = instance.getDataSource().getConnection();
             PreparedStatement preparedStatement = connection.prepareStatement("UPDATE scs_claims_1 SET chunks = ? WHERE owner_uuid = ? AND claim_name = ?")) {
            preparedStatement.setString(1, serializeChunks(chunks));
            preparedStatement.setString(2, claim.getUUID().toString());
            preparedStatement.setString(3, claim.getName());
            return preparedStatement.executeUpdate() > 0;
        } catch (SQLException e) {
            instance.getLogger().severe("Failed to update the chunks of claim '" + claim.getName() + "' in database: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Remove a chunk from a claim
     *
     * @param claim The target claim
     * @param chunk The chunk to remove
     * @return true if the merge process was initiated successfully
     */
    public CompletableFuture<Boolean> removeClaimChunk(Claim claim, Chunk chunk){
        return claimTask(() -> {
            try {
            	Chunk own;
            	Set<Chunk> chunks;
            	synchronized (claimWriteLock) {
            		// Only a chunk this claim holds, and only while it holds it: a stale caller never frees a chunk
            		// that belongs to another claim now.
            		own = findClaimChunk(claim, chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
            		if (own == null || listClaims.get(own) != claim) return false;
            		chunks = new CustomSet<>(claim.getChunks());
            		chunks.remove(own);
            		if (chunks.isEmpty()) return false;
            		
            		// The database first: a removal that could not be written is not shown as done.
            		if (!writeChunks(claim, chunks)) return false;
            		claim.setChunks(chunks);
            		listClaims.removeIfClaim(own, claim);
            	}
            	
            	// Remove bossbar and maps
                if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().deleteMarker(Set.of(own));
                if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().deleteMarker(Set.of(own));
                if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().deleteMarker(Set.of(own));
            	instance.executeSync(() -> instance.getBossBars().deactivateBossBar(Set.of(own)));
                updateWeatherChunk(claim);
                updateFlyChunk(claim);
                getMapAutoForChunks(chunks);
                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to remove chunk from claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Add a chunk to a claim
     * 
     * @param claim The target claim
     * @param chunk The target chunk
     * @return true if the merge process was initiated successfully
     */
    public CompletableFuture<Boolean> addClaimChunk(Claim claim, Chunk chunk){
    	// Here, not in the task: where the server cannot hand out a chunk without loading it (before 1.19.4), it is
    	// loaded on the caller's thread, never on the plugin's threads.
    	Chunk stored = toStored(chunk);
        return claimTask(() -> {
            try {
            	Set<Chunk> chunks;
            	synchronized (claimWriteLock) {
            		// Checked again where it is written: of two players taking this chunk at once, the second is
            		// refused here (and given back what they paid by the caller) instead of overwriting the first.
            		if (listClaims.containsKey(stored)) return false;
	            	chunks = new CustomSet<>(claim.getChunks());
	            	if(!chunks.add(stored)) return false;
	            	
	            	// The database first: a chunk that could not be written is never shown as claimed.
	            	if (!writeChunks(claim, chunks)) return false;
	            	claim.setChunks(chunks);
	            	listClaims.put(stored,claim);
            	}
            	
            	// Add bossbar and maps
                if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().createClaimZone(claim);
                if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().createClaimZone(claim);
                if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().createClaimZone(claim);
                keepChunksLoaded(Set.of(stored));
            	instance.executeSync(() -> instance.getBossBars().activateBossBar(Set.of(stored)));
                updateWeatherChunk(claim);
                updateFlyChunk(claim);
                getMapAutoForChunks(chunks);
                return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to add chunk to claim: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }
    
    /**
     * The chunk to keep in a claim: a lookup-only chunk ({@code SafeChunk}) is never stored, the real chunk at its
     * coordinates is (without loading it).
     *
     * @param chunk The chunk
     * @return a chunk that can be stored
     */
    private static Chunk toStored(Chunk chunk) {
    	return chunk instanceof SafeChunk ? chunkAt(chunk.getWorld(), chunk.getX(), chunk.getZ()) : chunk;
    }

    /**
     * Merges claims into one.
     *
     * @param claim1 the primary claim to merge into
     * @param claims the set of claims to merge with claim1
     * @return true if the merge process was initiated successfully
     */
    public CompletableFuture<Boolean> mergeClaims(Claim claim1, CustomSet<Claim> claims) {
        return claimTask(() -> {
            try {
            	UUID uuid = claim1.getUUID();
            	String uuid_string = uuid.toString();
            	synchronized (claimWriteLock) {
            		// All of them still the owner's, none being bought: a stale caller merges nothing
            		CustomSet<Claim> ownerClaims = playerClaims.get(uuid);
            		if (ownerClaims == null || !ownerClaims.contains(claim1) || salesInProgress.contains(claim1)) return false;
            		for (Claim claim : claims) {
            			if (claim == claim1 || !ownerClaims.contains(claim) || salesInProgress.contains(claim)) return false;
            		}

            		// The database first, in one transaction: the main claim gets the chunks, the others go
            		Set<Chunk> merged = new CustomSet<>(claim1.getChunks());
            		claims.forEach(claim -> merged.addAll(claim.getChunks()));
            		String chunksData = serializeChunks(merged);
            		try (Connection connection = instance.getDataSource().getConnection()) {
            			connection.setAutoCommit(false);
            			try {
            				try (PreparedStatement preparedStatement = connection.prepareStatement("UPDATE scs_claims_1 SET chunks = ? WHERE owner_uuid = ? AND claim_name = ?")) {
            					preparedStatement.setString(1, chunksData);
            					preparedStatement.setString(2, uuid_string);
            					preparedStatement.setString(3, claim1.getName());
            					preparedStatement.executeUpdate();
            				}
            				try (PreparedStatement preparedStatement = connection.prepareStatement("DELETE FROM scs_claims_1 WHERE owner_uuid = ? AND claim_name = ?")) {
            					for (Claim claim : claims) {
            						preparedStatement.setString(1, uuid_string);
            						preparedStatement.setString(2, claim.getName());
            						preparedStatement.addBatch();
            					}
            					preparedStatement.executeBatch();
            				}
            				connection.commit();
            			} catch (SQLException e) {
            				connection.rollback();
            				throw e;
            			} finally {
            				connection.setAutoCommit(true);
            			}
            		} catch (SQLException e) {
            			instance.getLogger().severe("Failed to merge claims in database, nothing was changed: " + e.getMessage());
            			e.printStackTrace();
            			return false;
            		}

            		// Then the claims in use, in the same step
            		for (Claim claim : claims) {
            			Set<Chunk> chunks = claim.getChunks();
            			chunks.forEach(c -> listClaims.put(c, claim1));
            			claim1.addChunks(chunks);
            		}
            		ownerClaims.removeAll(claims);
            	}

	            // Boss bars, maps, weather and fly of the merged chunks
	            for (Claim claim : claims) {
	            	Set<Chunk> chunks = claim.getChunks();
	            	instance.executeSync(() -> instance.getBossBars().activateBossBar(chunks));
	                getMapAutoForChunks(chunks);
	            }
	            if (instance.getSettings().getBooleanSetting("dynmap")) instance.getDynmap().updateName(claim1);
	            if (instance.getSettings().getBooleanSetting("bluemap")) instance.getBluemap().updateName(claim1);
	            if (instance.getSettings().getBooleanSetting("pl3xmap")) instance.getPl3xMap().updateName(claim1);
	            updateWeatherChunk(claim1);
	            updateFlyChunk(claim1);

	            // Update claims count of the owner
	            if (!SERVER_UUID.equals(uuid)) {
	            	CPlayer cPlayer = instance.getPlayerMain().getCPlayer(uuid);
	            	if (cPlayer != null) cPlayer.setClaimsCount(cPlayer.getClaimsCount()-claims.size());
	            }
	            return true;
            } catch (Exception e) {
                instance.getLogger().severe("Failed to merge claims: " + e.getMessage());
                e.printStackTrace();
                return false;
            }
        });
    }

    /**
     * Displays particles around the specified chunks for claiming.
     * Particles are shown only at the borders of the chunks and not between adjacent chunks.
     *
     * @param player the player claiming the chunks
     * @param chunks the set of chunks to be displayed
     * @param claim  whether the chunks are being claimed or not
     * @param see if its from the /claim see command
     */
    public void displayChunksNotEnter(Player player, CustomSet<Chunk> chunks) {
    	
    	if(chunksParticles.containsAll(chunks)) return;
    	
    	chunksParticles.addAll(chunks);
        Particle.DustOptions dustOptions = new Particle.DustOptions(Color.fromRGB(255, 0, 0), 1.5f);

        CompletableFuture<Set<Location>> futureLocations = getParticleLocations(chunks);
        
        futureLocations.thenAccept(particleLocations -> {
	        if (instance.isFolia()) {
	            final World world = player.getWorld();
	            final Map<Long, List<Location>> byChunk = groupLocationsByChunk(particleLocations);
	            final int[] counter = {0};
	            Bukkit.getAsyncScheduler().runAtFixedRate(instance, task -> {
	                if (counter[0] >= 10) {
	                    task.cancel();
	                    chunksParticles.removeAll(chunks);
	                    return;
	                }
	                spawnParticlesByRegion(world, byChunk, dustOptions);
	                counter[0]++;
	            }, 0, 500, TimeUnit.MILLISECONDS);
	        } else {
	            new BukkitRunnable() {
	                int counter = 0;
	
	                @Override
	                public void run() {
	                    if (counter >= 10) {
	                        this.cancel();
	                        chunksParticles.removeAll(chunks);
	                        return;
	                    }
	                    World world = player.getWorld();
	                    particleLocations.forEach(location -> world.spawnParticle(Compat.DUST, location, 1, 0, 0, 0, 0, dustOptions));
	                    counter++;
	                }
	            }.runTaskTimerAsynchronously(instance, 0, 10L);
	        }
        });
    }

    /**
     * Displays particles around the specified chunks for claiming.
     * Particles are shown only at the borders of the chunks and not between adjacent chunks.
     *
     * @param player the player claiming the chunks
     * @param chunks the set of chunks to be displayed
     * @param claim  whether the chunks are being claimed or not
     * @param see if its from the /claim see command
     */
    public void displayChunks(Player player, CustomSet<Chunk> chunks, boolean claim, boolean see) {
    	
    	if(chunksParticles.containsAll(chunks)) return;
    	
    	chunksParticles.addAll(chunks);
        Particle.DustOptions dustOptions = getDustOptions(player, claim, see);

        CompletableFuture<Set<Location>> futureLocations = getParticleLocations(chunks);
        
        futureLocations.thenAccept(particleLocations -> {
	        if (instance.isFolia()) {
	            final World world = player.getWorld();
	            final Map<Long, List<Location>> byChunk = groupLocationsByChunk(particleLocations);
	            final int[] counter = {0};
	            Bukkit.getAsyncScheduler().runAtFixedRate(instance, task -> {
	                if (counter[0] >= 10) {
	                    task.cancel();
	                    chunksParticles.removeAll(chunks);
	                    return;
	                }
	                spawnParticlesByRegion(world, byChunk, dustOptions);
	                counter[0]++;
	            }, 0, 500, TimeUnit.MILLISECONDS);
	        } else {
	            new BukkitRunnable() {
	                int counter = 0;
	
	                @Override
	                public void run() {
	                    if (counter >= 10) {
	                        this.cancel();
	                        instance.executeSync(() -> {
	                        	chunksParticles.removeAll(chunks);
	                        });
	                        return;
	                    }
	                    World world = player.getWorld();
	                    particleLocations.forEach(location -> world.spawnParticle(Compat.DUST, location, 1, 0, 0, 0, 0, dustOptions));
	                    counter++;
	                }
	            }.runTaskTimerAsynchronously(instance, 0, 10L);
	        }
        });
    }

    /**
     * Determines the particle options based on the player's claim status.
     *
     * @param player the player
     * @param claim  whether the chunk is being claimed or not
     * @param see if its from the /claim see command
     * @return the dust options for the particles
     */
    private Particle.DustOptions getDustOptions(Player player, boolean claim, boolean see) {
        if (!claim && !see) {
            Chunk chunk = player.getLocation().getChunk();
            if (checkIfClaimExists(chunk)) {
                String playerName = player.getName();
                if (player.getUniqueId().equals(listClaims.get(chunk).getUUID())) {
                    return new Particle.DustOptions(Color.fromRGB(0, 255, 0), 1.5f);
                } else {
                    return new Particle.DustOptions(Color.fromRGB(255, 0, 0), 1.5f);
                }
            } else {
                return new Particle.DustOptions(Color.fromRGB(255, 255, 255), 1.5f);
            }
        } else if (see) {
        	return new Particle.DustOptions(Color.fromRGB(124, 0, 255), 1.5f);
        } else {
        	return new Particle.DustOptions(Color.fromRGB(0, 255, 0), 1.5f);
        }
    }

    /**
     * Generates a set of locations for particle spawning around the specified chunks.
     * Particles are shown only at the borders of the chunks and not between adjacent chunks.
     *
     * @param chunks the set of chunks
     * @return the set of locations for particle spawning
     */
    private CompletableFuture<Set<Location>> getParticleLocations(Set<Chunk> chunks) {
        CustomSet<Location> locations = new CustomSet<>();

        // Coordinate set of the claim's chunks (no chunk loading needed: a border side is drawn
        // only where the adjacent chunk is not part of the claim, which is a pure coordinate test).
        Set<Long> chunkKeys = new HashSet<>();
        for (Chunk chunk : chunks) {
            chunkKeys.add(chunkKey(chunk.getX(), chunk.getZ()));
        }

        for (Chunk chunk : chunks) {
            World world = chunk.getWorld();
            int cx = chunk.getX();
            int cz = chunk.getZ();
            int xStart = cx << 4;
            int zStart = cz << 4;
            int xEnd = xStart + 15;
            int zEnd = zStart + 15;
            int yStart = world.getMinHeight();
            int yEnd = world.getMaxHeight() - 1;

            if (!chunkKeys.contains(chunkKey(cx - 1, cz))) {
                for (int y = yStart; y <= yEnd; y += 2) {
                    for (int z = zStart; z <= zEnd; z += 2) {
                        locations.add(new Location(world, xStart, y, z));
                    }
                }
            }
            if (!chunkKeys.contains(chunkKey(cx + 1, cz))) {
                for (int y = yStart; y <= yEnd; y += 2) {
                    for (int z = zStart; z <= zEnd; z += 2) {
                        locations.add(new Location(world, xEnd + 1, y, z));
                    }
                }
            }
            if (!chunkKeys.contains(chunkKey(cx, cz - 1))) {
                for (int y = yStart; y <= yEnd; y += 2) {
                    for (int x = xStart; x <= xEnd; x += 2) {
                        locations.add(new Location(world, x, y, zStart));
                    }
                }
            }
            if (!chunkKeys.contains(chunkKey(cx, cz + 1))) {
                for (int y = yStart; y <= yEnd; y += 2) {
                    for (int x = xStart; x <= xEnd; x += 2) {
                        locations.add(new Location(world, x, y, zEnd + 1));
                    }
                }
            }
        }

        return CompletableFuture.completedFuture(locations);
    }


    /**
     * Method to display a chunk when radius claiming.
     *
     * @param player the player claiming the chunk
     * @param radius the radius around the central chunk to be displayed
     */
    public void displayChunkBorderWithRadius(Player player, int radius) {
        Particle.DustOptions dustOptions = new Particle.DustOptions(Color.fromRGB(0, 255, 0), 1.5f);
        if (instance.isFolia()) {
        	Bukkit.getRegionScheduler().run(instance, player.getLocation(), chunktask -> {
        		Chunk centralChunk = player.getLocation().getChunk();
            	if(chunksParticles.contains(centralChunk)) return;
            	chunksParticles.add(centralChunk);
        		final int[] counter = {0};
                Bukkit.getRegionScheduler().runAtFixedRate(instance, player.getLocation(), task -> {
                    if (counter[0] >= 10) {
                        task.cancel();
                        chunksParticles.remove(centralChunk);
                        return;
                    }
                    World world = player.getWorld();
                    int xStart = (centralChunk.getX() - radius) << 4;
                    int zStart = (centralChunk.getZ() - radius) << 4;
                    int xEnd = (centralChunk.getX() + radius + 1) << 4;
                    int zEnd = (centralChunk.getZ() + radius + 1) << 4;
                    int yStart = world.getMinHeight();
                    int yEnd = world.getMaxHeight() - 1;
                    for (int y = yStart; y <= yEnd; y+=2) {
                        for (int x = xStart; x < xEnd; x+=2) {
                            world.spawnParticle(Compat.DUST, new Location(world, x, y, zStart), 1, 0, 0, 0, 0, dustOptions);
                            world.spawnParticle(Compat.DUST, new Location(world, x, y, zEnd), 1, 0, 0, 0, 0, dustOptions);
                        }
                        for (int z = zStart; z < zEnd; z+=2) {
                            world.spawnParticle(Compat.DUST, new Location(world, xStart, y, z), 1, 0, 0, 0, 0, dustOptions);
                            world.spawnParticle(Compat.DUST, new Location(world, xEnd, y, z), 1, 0, 0, 0, 0, dustOptions);
                        }
                    }
                    counter[0]++;
                }, 1, 10);
        	});
            return;
        }
		Chunk centralChunk = player.getLocation().getChunk();
    	if(chunksParticles.contains(centralChunk)) return;
    	chunksParticles.add(centralChunk);
        new BukkitRunnable() {
            int counter = 0;
            @Override
            public void run() {
                if (counter >= 10) {
                    this.cancel();
                    chunksParticles.remove(centralChunk);
                    return;
                }
                World world = player.getWorld();
                int xStart = (centralChunk.getX() - radius) << 4;
                int zStart = (centralChunk.getZ() - radius) << 4;
                int xEnd = (centralChunk.getX() + radius + 1) << 4;
                int zEnd = (centralChunk.getZ() + radius + 1) << 4;
                int yStart = world.getMinHeight();
                int yEnd = world.getMaxHeight() - 1;
                for (int y = yStart; y <= yEnd; y+=2) {
                    for (int x = xStart; x < xEnd; x+=2) {
                        world.spawnParticle(Compat.DUST, new Location(world, x, y, zStart), 1, 0, 0, 0, 0, dustOptions);
                        world.spawnParticle(Compat.DUST, new Location(world, x, y, zEnd), 1, 0, 0, 0, 0, dustOptions);
                    }
                    for (int z = zStart; z < zEnd; z+=2) {
                        world.spawnParticle(Compat.DUST, new Location(world, xStart, y, z), 1, 0, 0, 0, 0, dustOptions);
                        world.spawnParticle(Compat.DUST, new Location(world, xEnd, y, z), 1, 0, 0, 0, 0, dustOptions);
                    }
                }

                counter++;
            }
        }.runTaskTimerAsynchronously(instance, 0, 10L);
    }

    /**
     * Method to send help for commands.
     *
     * @param player the player requesting help
     * @param help the help message
     * @param cmd the command for which help is requested
     */
    public void getHelp(Player player, String help, String cmd) {
    	if(help.equalsIgnoreCase("no arg")) {
            if(cmd.equalsIgnoreCase("claim")) {
            	player.sendMessage(instance.getLanguage().getMessage("available-args").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%args%", String.join(", ", commandArgsClaim)));
            } else if (cmd.equalsIgnoreCase("scs")) {
            	player.sendMessage(instance.getLanguage().getMessage("available-args").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%args%", String.join(", ", commandArgsScs)));
            } else if (cmd.equalsIgnoreCase("parea") || cmd.equalsIgnoreCase("protectedarea")) {
            	player.sendMessage(instance.getLanguage().getMessage("available-args").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%args%", String.join(", ", commandArgsParea)));
            }
            return;
    	}
        String help_msg = instance.getLanguage().getMessage("help-command." + cmd + "-" + help.toLowerCase());
        if (!help_msg.isEmpty()) {
            player.sendMessage(instance.getLanguage().getMessage("help-separator"));
            player.sendMessage(help_msg);
            player.sendMessage(instance.getLanguage().getMessage("help-separator"));
            return;
        }
        if(cmd.equalsIgnoreCase("claim")) {
        	player.sendMessage(instance.getLanguage().getMessage("sub-arg-not-found").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%arg%", help).replace("%args%", String.join(", ", commandArgsClaim)));
        } else if (cmd.equalsIgnoreCase("scs")) {
        	player.sendMessage(instance.getLanguage().getMessage("sub-arg-not-found").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%arg%", help).replace("%args%", String.join(", ", commandArgsScs)));
        } else if (cmd.equalsIgnoreCase("parea") || cmd.equalsIgnoreCase("protectedarea")) {
        	player.sendMessage(instance.getLanguage().getMessage("sub-arg-not-found").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%arg%", help).replace("%args%", String.join(", ", commandArgsParea)));
        }
    }
    
    /**
     * Method to send help for commands.
     *
     * @param sender The command sender
     * @param help the help message
     * @param cmd the command for which help is requested
     */
    public void getHelp(CommandSender sender, String help, String cmd) {
    	if(help.equalsIgnoreCase("no arg")) {
            if(cmd.equalsIgnoreCase("claim")) {
            	sender.sendMessage(instance.getLanguage().getMessage("available-args").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%args%", String.join(", ", commandArgsClaim)));
            } else if (cmd.equalsIgnoreCase("scs")) {
            	sender.sendMessage(instance.getLanguage().getMessage("available-args").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%args%", String.join(", ", commandArgsScs)));
            }
            return;
    	}
        String help_msg = instance.getLanguage().getMessage("help-command." + cmd + "-" + help.toLowerCase());
        if (!help_msg.isEmpty()) {
        	sender.sendMessage(instance.getLanguage().getMessage("help-separator"));
        	sender.sendMessage(help_msg);
        	sender.sendMessage(instance.getLanguage().getMessage("help-separator"));
            return;
        }
        if(cmd.equalsIgnoreCase("claim")) {
        	sender.sendMessage(instance.getLanguage().getMessage("sub-arg-not-found").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%arg%", help).replace("%args%", String.join(", ", commandArgsClaim)));
        } else if (cmd.equalsIgnoreCase("scs")) {
        	sender.sendMessage(instance.getLanguage().getMessage("sub-arg-not-found").replace("%help-separator%", instance.getLanguage().getMessage("help-separator")).replace("%arg%", help).replace("%args%", String.join(", ", commandArgsScs)));
        }
    }
    
    /**
     * Checks if there are no claims within a specified radius around a given chunk,
     * excluding claims that belong to the player.
     *
     * @param centerChunk The central chunk from which to check.
     * @param distance    The radius, in chunks, within which to check for claims.
     * @param playerName  The name of the player to exclude their claims.
     * @return true if there are no conflicting claims within the specified radius, false otherwise.
     */
    public boolean isAreaClaimFreeSync(Chunk centerChunk, int distance, String playerName) {
        return isAreaClaimFreeSync(centerChunk, distance, claim -> claim.getOwner().equals(playerName));
    }

    /**
     * Checks if there are no claims of another owner within a radius around a chunk (the owner by account).
     *
     * @param centerChunk The central chunk from which to check.
     * @param distance    The radius, in chunks, within which to check for claims.
     * @param ownerId     The UUID of the player whose claims do not count.
     * @return true if there are no conflicting claims within the specified radius, false otherwise.
     */
    public boolean isAreaClaimFreeSync(Chunk centerChunk, int distance, UUID ownerId) {
        return isAreaClaimFreeSync(centerChunk, distance, claim -> claim.getUUID().equals(ownerId));
    }

    /**
     * Checks if there are no claims within a radius around a chunk, but the ones {@code own} accepts.
     */
    private boolean isAreaClaimFreeSync(Chunk centerChunk, int distance, java.util.function.Predicate<Claim> own) {
        if (distance <= 0) {
            return true;
        }

        World world = centerChunk.getWorld();
        String worldName = world.getName();
        int centerX = centerChunk.getX();
        int centerZ = centerChunk.getZ();

        // The square by coordinates when it is smaller than the list of claimed chunks: this runs on tick threads
        // (auto-claim), where reading every claimed chunk of the server for each chunk walked into is too much.
        long side = 2L * distance + 1;
        if (side * side <= listClaims.size()) {
            for (int x = centerX - distance; x <= centerX + distance; x++) {
                for (int z = centerZ - distance; z <= centerZ + distance; z++) {
                    Claim claim = listClaims.getByCoords(worldName, x, z);
                    if (claim != null && !own.test(claim)) return false;
                }
            }
            return true;
        }

        for (Map.Entry<Chunk, Claim> entry : listClaims.entrySet()) {
            Chunk chunk = entry.getKey();
            Claim claim = entry.getValue();
            if (chunk.getWorld().equals(world)) {
                int chunkX = chunk.getX();
                int chunkZ = chunk.getZ();

                int deltaX = Math.abs(chunkX - centerX);
                int deltaZ = Math.abs(chunkZ - centerZ);

                if (deltaX <= distance && deltaZ <= distance && !own.test(claim)) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * Checks that no claim of a third owner is within a radius of any chunk of a claim about to change hands: the
     * claim itself and the new owner's claims do not count.
     *
     * @param target   The claim.
     * @param distance The radius, in chunks.
     * @param ownerId  The UUID of the new owner.
     * @return A CompletableFuture that resolves to true if there are no conflicting claims, false otherwise.
     */
    public CompletableFuture<Boolean> isAreaClaimFreeAround(Claim target, int distance, UUID ownerId) {
        if (distance <= 0) return CompletableFuture.completedFuture(true);
        Set<Chunk> chunks = new HashSet<>(target.getChunks());
        return instance.supplyAsync(() -> {
            for (Chunk chunk : chunks) {
                if (!isAreaClaimFreeSync(chunk, distance, claim -> claim == target || claim.getUUID().equals(ownerId))) return false;
            }
            return true;
        });
    }

    /**
     * Asynchronously checks if there are no claims within a specified radius around a given chunk,
     * excluding claims that belong to the player.
     *
     * @param centerChunk The central chunk from which to check.
     * @param distance    The radius, in chunks, within which to check for claims.
     * @param playerName  The name of the player to exclude their claims.
     * @return A CompletableFuture that resolves to true if there are no conflicting claims, false otherwise.
     */
    public CompletableFuture<Boolean> isAreaClaimFree(Chunk centerChunk, int distance, String playerName) {
        return instance.supplyAsync(() -> isAreaClaimFreeSync(centerChunk, distance, playerName));
    }

    /**
     * Asynchronously checks if there are no claims of another owner within a radius around a chunk (by account).
     *
     * @param centerChunk The central chunk from which to check.
     * @param distance    The radius, in chunks, within which to check for claims.
     * @param ownerId     The UUID of the player whose claims do not count.
     * @return A CompletableFuture that resolves to true if there are no conflicting claims, false otherwise.
     */
    public CompletableFuture<Boolean> isAreaClaimFree(Chunk centerChunk, int distance, UUID ownerId) {
        return instance.supplyAsync(() -> isAreaClaimFreeSync(centerChunk, distance, ownerId));
    }

    /**
     * Method to get the direction (north, south, east or west).
     *
     * @param yaw the yaw angle
     * @return the direction as a string
     */
    private String getDirection(float yaw) {
        yaw = yaw % 360;
        if (yaw < 0) yaw += 360;
        if (0 <= yaw && yaw < 45) return instance.getLanguage().getMessage("map-direction-south");
        else if (45 <= yaw && yaw < 135) return instance.getLanguage().getMessage("map-direction-west");
        else if (135 <= yaw && yaw < 225) return instance.getLanguage().getMessage("map-direction-north");
        else if (225 <= yaw && yaw < 315) return instance.getLanguage().getMessage("map-direction-east");
        else if (315 <= yaw && yaw < 360.0) return instance.getLanguage().getMessage("map-direction-south");
        else return "Unknown";
    }

    /**
     * Method to get the map for a player.
     *
     * @param player the player requesting the map
     * @param to the chunk to be displayed on the map
     * @param check if its automap or not
     */
    public void getMap(Player player, Chunk to, boolean check) {
        instance.executeAsync(() -> {
            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
            if (cPlayer == null) return;

            boolean scoreboard = instance.getSettings().getSetting("map-type").equals("scoreboard") && check;
            CScoreboard cScoreboard = scoreboard ? cPlayer.getScoreboard() : null;
            
            // List of map lines
            List<String> lines = new ArrayList<>();
            
            if (scoreboard && cScoreboard != null) {
                lines.add("§e  ");
            }

            String direction = getDirection(player.getLocation().getYaw());
            Chunk centerChunk = to;
            int centerX = centerChunk.getX();
            int centerZ = centerChunk.getZ();
            boolean isClaimed = checkIfClaimExists(centerChunk);

            String name = isClaimed 
                ? instance.getLanguage().getMessage("map-actual-claim-name-message").replace("%name%", getClaimNameByChunk(centerChunk))
                : instance.getLanguage().getMessage("map-no-claim-name-message");
            String coords = instance.getLanguage().getMessage("map-coords-message")
                .replace("%coords%", centerX + "," + centerZ)
                .replace("%direction%", direction);
            String colorRelationNoClaim = instance.getLanguage().getMessage("map-no-claim-color");
            String colorCursor = instance.getLanguage().getMessage("map-cursor-color");
            String symbolNoClaim = instance.getLanguage().getMessage("map-symbol-no-claim");
            String symbolClaim = instance.getLanguage().getMessage("map-symbol-claim");
            String mapCursor = instance.getLanguage().getMessage("map-cursor");
            String worldName = centerChunk.getWorld().getName();

            // Symbol of a chunk, from its coordinates only: the map never loads (or generates) the chunks it shows.
            BiFunction<Integer, Integer, String> getChunkSymbol = (x, z) -> {
            	if (x == centerX && z == centerZ) return colorCursor + mapCursor + colorRelationNoClaim;
            	Claim claim = getClaim(worldName, x, z);
            	return claim != null
                    ? getRelation(player, claim) + symbolClaim + colorRelationNoClaim
                    : colorRelationNoClaim + symbolNoClaim;
            };

            Map<Integer, String> legendMap = new HashMap<>();
            legendMap.put(-3, "  " + name + (isClaimed ? " " + instance.getLanguage().getMessage("map-actual-claim-name-message-owner")
                .replace("%owner%", listClaims.get(centerChunk).getOwner()) : ""));
            legendMap.put(-2, "  " + coords);
            legendMap.put(0, "  " + instance.getLanguage().getMessage("map-legend-you").replace("%cursor-color%", colorCursor));
            legendMap.put(1, "  " + instance.getLanguage().getMessage("map-legend-free").replace("%no-claim-color%", colorRelationNoClaim));
            legendMap.put(2, "  " + instance.getLanguage().getMessage("map-legend-yours").replace("%claim-relation-member%", instance.getLanguage().getMessage("map-claim-relation-member")));
            legendMap.put(3, "  " + instance.getLanguage().getMessage("map-legend-other").replace("%claim-relation-visitor%", instance.getLanguage().getMessage("map-claim-relation-visitor")));

            StringBuilder mapMessage = new StringBuilder("\n").append(colorRelationNoClaim);

            Runnable mapLogic = () -> IntStream.rangeClosed(-4, 4).forEach(dz -> {
                StringBuilder line = new StringBuilder(colorRelationNoClaim);
                IntStream.rangeClosed(-10, 10).forEach(dx -> {
                    int[] offset = adjustDirection(dx, dz, direction);
                    String symbol = getChunkSymbol.apply(centerX + offset[0], centerZ + offset[1]);
                    mapMessage.append(symbol);
                    line.append(symbol);
                });
                if (legendMap.containsKey(dz)) {
                    String legend = legendMap.get(dz);
                    mapMessage.append(legend);
                    line.append(legend);
                }
                mapMessage.append("\n");
                lines.add(line.toString());
            });

            if (instance.isFolia()) {
                // Built here (claims only, by coordinates), shown on the player's own thread.
                mapLogic.run();
                instance.executeEntitySync(player, () -> {
                    if (scoreboard) {
                        updateScoreboard(cScoreboard, lines);
                    } else {
                        player.sendMessage(mapMessage.toString());
                    }
                });
            } else {
                mapLogic.run();
                if (scoreboard) {
                    updateScoreboard(cScoreboard, lines);
                } else {
                    instance.executeEntitySync(player, () -> player.sendMessage(mapMessage.toString()));
                }
            }
        });
    }

    /**
     * Updates the scoreboard for automap
     * 
     * @param cScoreboard The scoreboard to update.
     * @param lines The lines to update.
     */
    private void updateScoreboard(CScoreboard cScoreboard, List<String> lines) {
    	lines.add("§f ");
        int score = 11;
        Map<Integer,String> toRend = new LinkedHashMap<>();
        for (String line : differentiateDuplicates(lines)) {
        	toRend.put(score--, line);
        }
        cScoreboard.updateLines(toRend);
    }
    
    /**
     * Optimized method to check if the list contains duplicate strings and adds spaces to differentiate them.
     *
     * @param list the list of strings to check for duplicates
     * @return the updated list with differentiated strings
     */
    private List<String> differentiateDuplicates(List<String> list) {
        // Map to store how many times each string has been seen
        Map<String, Integer> stringCount = new HashMap<>();

        // Iterate over the list to count occurrences and differentiate duplicates
        for (int i = 0; i < list.size(); i++) {
            String original = list.get(i);
            int count = stringCount.getOrDefault(original, 0);

            if (count > 0) {
                // Create a new string with the required number of spaces
                list.set(i, original + " ".repeat(count));
            }

            // Update the map to increment the count for the current string
            stringCount.put(original, count + 1);
        }

        return list;
    }

    /**
     * Method to adjust direction (to get North, South, East or West).
     *
     * @param dx the x offset
     * @param dz the z offset
     * @param direction the direction as a string
     * @return an array of adjusted x and z offsets
     */
    private int[] adjustDirection(int dx, int dz, String direction) {
        int relX = dx, relZ = dz;
        if (direction.equalsIgnoreCase(instance.getLanguage().getMessage("map-direction-north"))) return new int[]{relX, relZ};
        if (direction.equalsIgnoreCase(instance.getLanguage().getMessage("map-direction-south"))) {
            relX = -dx;
            relZ = -dz;
            return new int[]{relX, relZ};
        }
        if (direction.equalsIgnoreCase(instance.getLanguage().getMessage("map-direction-east"))) {
            relX = -dz;
            relZ = dx;
            return new int[]{relX, relZ};
        }
        if (direction.equalsIgnoreCase(instance.getLanguage().getMessage("map-direction-west"))) {
            relX = dz;
            relZ = -dx;
            return new int[]{relX, relZ};
        }
        return new int[]{relX, relZ};
    }

    /**
     * Method to get the relation between a player and a claim.
     *
     * @param player the player
     * @param chunk the chunk representing the claim
     * @return the relation as a string
     */
    public String getRelation(Player player, Chunk chunk) {
    	return getRelation(player, listClaims.get(chunk));
    }
    
    /**
     * Method to get the relation between a player and a claim.
     *
     * @param player the player
     * @param claim the claim (may be null)
     * @return the relation as a string
     */
    public String getRelation(Player player, Claim claim) {
    	if(claim == null) return instance.getLanguage().getMessage("map-claim-relation-visitor");
    	return checkMembre(claim, player) ? instance.getLanguage().getMessage("map-claim-relation-member") : instance.getLanguage().getMessage("map-claim-relation-visitor");
    }
    
    /**
     * Method to update the weather in the claim.
     *
     * @param claim the claim to be updated
     * @param result the new weather state
     */
    public void updateWeatherChunk(Claim claim) {
		Set<Chunk> chunks = claim.getChunks();
		forPlayersIn(chunks, (p, c) -> {
			boolean value = claim.getPermissionForPlayer("Weather", p);
            if(value) {
            	p.resetPlayerWeather();
            } else {
            	p.setPlayerWeather(WeatherType.CLEAR);
            }
		});
    }

    /**
     * Method to update the fly in the claim.
     *
     * @param claim The claim to be updated
     * @param result the new fly state
     */
    public void updateFlyChunk(Claim claim) {
		if(instance.isFolia()) return;
		Set<Chunk> chunks = claim.getChunks();
		forPlayersIn(chunks, (p, c) -> {
			boolean value = claim.getPermissionForPlayer("Fly", p);
            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(p.getUniqueId());
            if (cPlayer == null) return;
            if(value) {
                if (cPlayer.getClaimAutofly()) {
                    instance.getPlayerMain().activePlayerFly(p);
                }
            } else {
                if (cPlayer.getClaimFly()) {
                    instance.getPlayerMain().removePlayerFly(p);
                }
            }
		});
    }
    
    /**
     * Method to reset the weather in the claim.
     *
     * @param claim the claim to be updated
     * @param result the new weather state
     */
    public void resetWeatherChunk(Claim claim) {
		forPlayersIn(claim.getChunks(), (p, c) -> p.resetPlayerWeather());
    }

    /**
     * Method to reset the fly in the claim.
     *
     * @param claim The claim to be updated
     * @param result the new fly state
     */
    public void resetFlyChunk(Claim claim) {
		forPlayersIn(claim.getChunks(), (p, c) -> {
            CPlayer cPlayer = instance.getPlayerMain().getCPlayer(p.getUniqueId());
            if (cPlayer != null && cPlayer.getClaimFly()) {
                instance.getPlayerMain().removePlayerFly(p);
            }
		});
    }
    
    /**
     * Sends the automap to the players
     *
     * @param chunks the chunks
     */
    public void getMapAutoForChunks(Set<Chunk> chunks) {
    	forPlayersIn(chunks, (p, c) -> {
    		CPlayer cPlayer = instance.getPlayerMain().getCPlayer(p.getUniqueId());
    		if(cPlayer != null && cPlayer.getClaimAutomap()) {
    			getMap(p,c,true);
    		}
    	});
    }
}