package fr.xyness.SCS;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import fr.xyness.SCS.Utils.MemberLimit;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Utils.RecentChecks;
import fr.xyness.SCS.Types.CustomSet;

/**
 * This class handles CPlayer management and methods
 */
public class CPlayerMain {

    /** A map of player uuid to CPlayer instances */
    private Map<UUID, CPlayer> players = new ConcurrentHashMap<>();

    /** A map of player uuid to players name instances */
    private Map<UUID, String> playersName = new ConcurrentHashMap<>();

    /** A map of players name to players uuid instances */
    private Map<String, UUID> playersUUID = new ConcurrentHashMap<>();

    /** The same, by name in lower case: a name is found in one step, whatever its case (the whole map was searched) */
    private Map<String, UUID> playersUUIDLower = new ConcurrentHashMap<>();

    /** A set of players in DB */
    private Set<UUID> playersRegistered = ConcurrentHashMap.newKeySet();

    /** A map of player names to their configuration settings */
    private Map<UUID, Map<String, Double>> playersConfigSettings = new ConcurrentHashMap<>();
    
    /** Map of ItemStacks for players head */
    private ConcurrentHashMap<String,ItemStack> playersHead = new ConcurrentHashMap<>();
    
    /** Map of players head hashed texture */
    private ConcurrentHashMap<String,String> playersHashedTexture = new ConcurrentHashMap<>();

    /** When each player's skin was last asked from Mojang or GeyserMC: once an hour at most, not at every join */
    private final RecentChecks skinChecks = new RecentChecks(60 * 60 * 1000L);
    
    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;
    
    /** Link of the mojang API */
    private final String MOJANG_API_URL = "https://api.mojang.com/users/profiles/minecraft/";
    
    /** Link of the mojang profile API */
    private final String MOJANG_PROFILE_API_URL = "https://sessionserver.mojang.com/session/minecraft/profile/";

    /** Link of the GeyserMC global skin API (Bedrock players, keyed by xuid) */
    private final String GEYSER_SKIN_API_URL = "https://api.geysermc.org/v2/skin/";

    /** Defines the rate limit for requests in milliseconds */
    private static final int RATE_LIMIT = 50;

    /** Schedules tasks to run after a specified delay using a single-threaded executor */
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

    /** Tracks the number of requests sent to calculate the scheduling delay for the next request */
    private int requestCount = 0;
    
    /** Pattern for matching claim permissions */
    public static final Pattern CLAIM_PATTERN = Pattern.compile("scs\\.claim\\.(\\d+)");
    
    /** Pattern for matching radius permissions */
    public static final Pattern RADIUS_PATTERN = Pattern.compile("scs\\.radius\\.(\\d+)");
    
    /** Pattern for matching delay permissions */
    public static final Pattern DELAY_PATTERN = Pattern.compile("scs\\.delay\\.(\\d+)");
    
    /** Pattern for matching cost permissions */
    public static final Pattern COST_PATTERN = Pattern.compile("scs\\.claim-cost\\.(\\d+(\\.\\d+)?)");
    
    /** Pattern for matching cost permissions */
    public static final Pattern CHUNK_COST_PATTERN = Pattern.compile("scs\\.chunk-cost\\.(\\d+(\\.\\d+)?)");
    
    /** Pattern for matching multiplier permissions */
    public static final Pattern MULTIPLIER_PATTERN = Pattern.compile("scs\\.claim-cost-multiplier\\.(\\d+(\\.\\d+)?)");
    
    /** Pattern for matching chunk multiplier permissions */
    public static final Pattern CHUNK_MULTIPLIER_PATTERN = Pattern.compile("scs\\.chunk-cost-multiplier\\.(\\d+(\\.\\d+)?)");
    
    /** Pattern for matching member permissions */
    public static final Pattern MEMBERS_PATTERN = Pattern.compile("scs\\.members\\.(\\d+)");
    
    /** Pattern for matching chunks permissions */
    public static final Pattern CHUNKS_PATTERN = Pattern.compile("scs\\.chunks\\.(\\d+)");
    
    /** Pattern for matching distance permissions */
    public static final Pattern DISTANCE_PATTERN = Pattern.compile("scs\\.distance\\.(\\d+)");
    
    /** Pattern for matching chunks total permissions */
    public static final Pattern CHUNKS_TOTAL_PATTERN = Pattern.compile("scs\\.chunks-total\\.(\\d+)");

    /**
     * Constructor for CPlayerMain
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public CPlayerMain(SimpleClaimSystem instance) {
    	this.instance = instance;
    }

    /**
     * Clears all maps and variables.
     */
    public void clearAll() {
        players.clear();
        playersConfigSettings.clear();
    }
    
    /**
     * Checks if the player's data has changed.
     *
     * @param player The player to check and update claims for.
     */
    public void checkPlayer(Player player) {
        instance.executeAsync(() -> {
            UUID uuid = player.getUniqueId();
            String playerName = player.getName();
            String oldName = playersName.get(uuid);

            if (!playersRegistered.contains(uuid) || oldName == null) {
            	playersRegistered.add(uuid);
                playersName.put(uuid, playerName);
                playersUUID.put(playerName, uuid);
                playersUUIDLower.put(playerName.toLowerCase(Locale.ROOT), uuid);

                String uuid_mojang;
                String textures;
                ItemStack playerHead;
                skinChecks.tryStart(uuid);
                if (isBedrockPlayer(uuid)) {
                    uuid_mojang = "none";
                    textures = getBedrockSkinURL(uuid);
                    playerHead = createPlayerHeadWithTexture(uuid.toString(), textures, (String) null);
                } else {
                    uuid_mojang = getUUIDFromMojang(playerName);
                    textures = getSkinURLWithoutDelay(uuid_mojang);
                    playerHead = createPlayerHeadWithTexture(uuid_mojang, textures);
                }
                playersHead.put(playerName, playerHead);
                playersHashedTexture.put(playerName, textures == null ? "none" : textures);

                try (Connection connection = instance.getDataSource().getConnection()) {
                    String dbProductName = connection.getMetaData().getDatabaseProductName().toLowerCase();
                    String updateQuery;

                    if (dbProductName.contains("sqlite")) {
                        updateQuery = "INSERT INTO scs_players(uuid_server, uuid_mojang, player_name, player_head, player_textures) VALUES(?, ?, ?, ?, ?) ON CONFLICT(uuid_server) DO UPDATE SET player_name = excluded.player_name";
                    } else if (dbProductName.contains("mysql")) {
                        updateQuery = "INSERT INTO scs_players(uuid_server, uuid_mojang, player_name, player_head, player_textures) VALUES(?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE player_name = VALUES(player_name)";
                    } else {
                        throw new UnsupportedOperationException("Unsupported database: " + dbProductName);
                    }

                    try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
                        preparedStatement.setString(1, uuid.toString());
                        preparedStatement.setString(2, uuid_mojang == null ? "none" : uuid_mojang);
                        preparedStatement.setString(3, playerName);
                        preparedStatement.setString(4, "");
                        preparedStatement.setString(5, textures == null ? "none" : textures);
                        preparedStatement.executeUpdate();
                    } catch (SQLException e) {
                        instance.getLogger().severe("Failed to insert/update player data: " + e.getMessage());
                        e.printStackTrace();
                    }
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to get database connection for player registration: " + e.getMessage());
                    e.printStackTrace();
                }

                instance.getLogger().info(playerName + " is now registered (" + uuid.toString() + ").");
                return;
            }

            if (!oldName.equals(playerName)) {
                instance.getLogger().info(oldName + " changed their name to " + playerName + " (" + uuid.toString() + "), new name saved.");
                playersUUID.remove(oldName);
                playersUUIDLower.remove(oldName.toLowerCase(Locale.ROOT), uuid);
                playersName.put(uuid, playerName);
                playersUUID.put(playerName, uuid);
                playersUUIDLower.put(playerName.toLowerCase(Locale.ROOT), uuid);

                CustomSet<Claim> claims = instance.getMain().getPlayerClaims(uuid);
                claims.forEach(c -> {
                    c.setOwner(playerName);
                    instance.getBossBars().activateBossBar(c.getChunks());
                });
                instance.getMain().setPlayerClaims(uuid, claims);
                
                try (Connection connection = instance.getDataSource().getConnection()) {
	                String updateQuery = "UPDATE scs_players SET player_name = ? WHERE uuid_server = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, playerName);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.executeUpdate();
	                } catch (SQLException e) {
	                    instance.getLogger().severe("Failed to update player name in scs_players: " + e.getMessage());
	                    e.printStackTrace();
	                }

	                updateQuery = "UPDATE scs_claims_1 SET owner_name = ? WHERE owner_uuid = ?";
	                try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
	                    preparedStatement.setString(1, playerName);
	                    preparedStatement.setString(2, uuid.toString());
	                    preparedStatement.executeUpdate();
	                } catch (SQLException e) {
	                    instance.getLogger().severe("Failed to update owner name in scs_claims_1: " + e.getMessage());
	                    e.printStackTrace();
	                }

                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to get database connection for name update: " + e.getMessage());
                    e.printStackTrace();
                }
            }

            // The skin was asked for less than an hour ago and the head is there: no new request
            boolean skinCheckDue = skinChecks.tryStart(uuid);
            if (!skinCheckDue && playersHead.containsKey(playerName)) return;

            if (isBedrockPlayer(uuid)) {
                String textures = getBedrockSkinURL(uuid);
                if (textures == null) {
                    if (!playersHead.containsKey(playerName)) {
                        playersHead.put(playerName, new ItemStack(Material.PLAYER_HEAD));
                    }
                    return;
                }

                if (textures.equals(playersHashedTexture.getOrDefault(playerName, "")) && playersHead.containsKey(playerName)) return;

                instance.getLogger().info(playerName + " (Bedrock) skin updated (" + uuid.toString() + "), new textures saved.");

                ItemStack head = createPlayerHeadWithTexture(uuid.toString(), textures, (String) null);
                playersHead.put(playerName, head);
                playersHashedTexture.put(playerName, textures);

                try (Connection connection = instance.getDataSource().getConnection()) {
                    String updateQuery = "UPDATE scs_players SET player_textures = ? WHERE uuid_server = ?";
                    try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
                        preparedStatement.setString(1, textures);
                        preparedStatement.setString(2, uuid.toString());
                        preparedStatement.executeUpdate();
                    } catch (SQLException e) {
                        instance.getLogger().severe("Failed to update Bedrock player textures: " + e.getMessage());
                        e.printStackTrace();
                    }
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to get database connection for Bedrock texture update: " + e.getMessage());
                    e.printStackTrace();
                }
                return;
            }

            String uuid_mojang = getUUIDFromMojang(playerName);
            if (uuid_mojang != null) {
                String textures = getSkinURLWithoutDelay(uuid_mojang);
                if (textures == null) return;
                
                if (textures.equals(playersHashedTexture.getOrDefault(playerName, ""))) return;

                instance.getLogger().info(playerName + " changed their skin (" + uuid.toString() + "), new textures saved.");

                ItemStack head = createPlayerHeadWithTexture(uuid_mojang, textures);
                playersHead.put(playerName, head);
                playersHashedTexture.put(playerName, textures);
                
                try (Connection connection = instance.getDataSource().getConnection()) {
                    String updateQuery = "UPDATE scs_players SET player_textures = ? WHERE uuid_server = ?";
                    try (PreparedStatement preparedStatement = connection.prepareStatement(updateQuery)) {
                        preparedStatement.setString(1, textures);
                        preparedStatement.setString(2, uuid.toString());
                        preparedStatement.executeUpdate();
                    } catch (SQLException e) {
                        instance.getLogger().severe("Failed to update player textures: " + e.getMessage());
                        e.printStackTrace();
                    }

                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to get database connection for texture update: " + e.getMessage());
                    e.printStackTrace();
                }

            } else if (!playersHead.containsKey(playerName)) {
                playersHead.put(playerName, new ItemStack(Material.PLAYER_HEAD));
            }

        });
    }
    
    /**
     * Loads player data from Bukkit and inserts it into the database.
     * If a player already exists in the database, their name is updated.
     */
    public void loadPlayers() {
        instance.getLogger().info("Loading players...");
        int i = 0;

        try (Connection connection = instance.getDataSource().getConnection()) {
        	
            String getQuery = "SELECT * FROM scs_players";
            try (PreparedStatement preparedStatement = connection.prepareStatement(getQuery)) {
                try (ResultSet resultSet = preparedStatement.executeQuery()) {
                    while (resultSet.next()) {
                    	UUID uuid = UUID.fromString(resultSet.getString("uuid_server"));
                    	String uuid_mojang = resultSet.getString("uuid_mojang");
                    	String playerName = resultSet.getString("player_name");
                    	String textures = resultSet.getString("player_textures");
                        ItemStack playerHead = isBedrockPlayer(uuid)
                                ? createPlayerHeadWithTexture(uuid.toString(), textures, (String) null)
                                : createPlayerHeadWithTexture(uuid_mojang, textures, playerName);
                        playersHead.put(playerName, playerHead);
                    	playersHashedTexture.put(playerName, textures);
                    	playersName.put(uuid, playerName);
                    	playersUUID.put(playerName, uuid);
                    	playersUUIDLower.put(playerName.toLowerCase(Locale.ROOT), uuid);
                    	playersRegistered.add(uuid);
                    	i++;
                    }
                } catch (SQLException e) {
                    instance.getLogger().severe("Failed to read player result set: " + e.getMessage());
                    e.printStackTrace();
                }
            } catch (SQLException e) {
                instance.getLogger().severe("Failed to prepare player query: " + e.getMessage());
                e.printStackTrace();
            }

        } catch (SQLException e) {
            instance.getLogger().severe("Failed to get database connection for loading players: " + e.getMessage());
            e.printStackTrace();
        }
        instance.getLogger().info("Loaded " + instance.getMain().getNumberSeparate(String.valueOf(i)) + " players.");
    }

    /**
     * Get or create a player head with the correct texture.
     *
     * @param playerName The name of the player.
     * @return The ItemStack representing the player's head.
     */
    public ItemStack getPlayerHead(String playerName) {
        ItemStack player_head = playersHead.computeIfAbsent(playerName, p -> {

        	ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        	SkullMeta meta = (SkullMeta) head.getItemMeta();
        	if(meta != null) {
        		try {
        			PlayerProfile profile = Bukkit.createPlayerProfile(playerName);
        			if(profile != null) {
        				meta.setOwnerProfile(profile);
        			}
        		} catch (IllegalArgumentException ignored) {
        			// Invalid name (e.g. a Bedrock '.' prefix) — keep a plain head
        		}
        		head.setItemMeta(meta);
        	}
        	return head;

        });

        if(player_head == null) {
        	ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        	SkullMeta meta = (SkullMeta) head.getItemMeta();
        	if(meta != null) {
        		try {
        			PlayerProfile profile = Bukkit.createPlayerProfile(playerName);
        			if(profile != null) {
        				meta.setOwnerProfile(profile);
        			}
        		} catch (IllegalArgumentException ignored) {
        			// Invalid name (e.g. a Bedrock '.' prefix) — keep a plain head
        		}
        		head.setItemMeta(meta);
        	}
        	return head;
        } else {
        	return player_head.clone();
        }
    }
    
    /**
     * Adds dashes to a UUID string if they are missing.
     *
     * @param uuid The UUID string without dashes.
     * @return The UUID string with dashes.
     */
    private String addDashesToUUID(String uuid) {
        if (uuid.length() == 32) {
            return uuid.replaceFirst(
                    "([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})",
                    "$1-$2-$3-$4-$5"
            );
        }
        return uuid;
    }
    
    /**
     * Creates an ItemStack of a player head with the specified texture.
     *
     * @param uuid The UUID of the player.
     * @param texture The texture of the player's head
     * @return An ItemStack representing the player's head with the applied texture.
     */
    public ItemStack createPlayerHeadWithTexture(String uuid, String texture) {
        return createPlayerHeadWithTexture(uuid, texture, (String) null);
    }

    /**
     * Creates an ItemStack of a player head with the specified texture and player name.
     *
     * @param uuid       The UUID of the player.
     * @param texture    The texture URL of the player's head.
     * @param playerName The name of the player (used for profile, can be null).
     * @return An ItemStack representing the player's head with the applied texture.
     */
    public ItemStack createPlayerHeadWithTexture(String uuid, String texture, String playerName) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD, 1);
        SkullMeta meta = (SkullMeta) head.getItemMeta();

        if (meta != null && uuid != null && !uuid.isBlank() && texture != null && !texture.isBlank() && !texture.equals("none") && !uuid.equals("none")) {
            String profileName = (playerName != null && !playerName.isBlank()) ? playerName : "SCSPlayer";
            PlayerProfile profile = Bukkit.createPlayerProfile(UUID.fromString(uuid), profileName);
            if(texture != null) {
                try {
                	URI uri = URI.create(texture);
                    URL url = uri.toURL();
                    PlayerTextures textures = profile.getTextures();
                    textures.setSkin(url);
                    profile.setTextures(textures);
                    meta.setOwnerProfile(profile);
                    head.setItemMeta(meta);
                } catch (MalformedURLException e) {
                    return head;
                }
            }
        }
        return head;
    }
    
    /**
     * Creates an ItemStack of a player head with the specified texture, title, and lore.
     *
     * @param texture The texture hash of the player's head.
     * @param title   The display name for the item, or null for no name.
     * @param lore    The lore lines for the item, or null/empty for no lore.
     * @return An ItemStack representing the player's head with the applied texture.
     */
    public ItemStack createPlayerHeadWithTexture(String texture, String title, List<String> lore) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD, 1);
        SkullMeta meta = (SkullMeta) head.getItemMeta();

        if (meta != null && texture != null && !texture.isBlank()) {
            PlayerProfile profile = Bukkit.createPlayerProfile(UUID.randomUUID());
            if(texture != null) {
                try {
                	URI uri = URI.create("http://textures.minecraft.net/texture/"+texture);
                    URL url = uri.toURL();
                    PlayerTextures textures = profile.getTextures();
                    textures.setSkin(url);
                    profile.setTextures(textures);
                    meta.setOwnerProfile(profile);
                    if(title != null) meta.setDisplayName(title);
                    if(lore != null && !lore.isEmpty()) meta.setLore(lore);
                    head.setItemMeta(meta);
                } catch (MalformedURLException e) {
                    return head;
                }
            }
        }
        return head;
    }
    
    /**
     * Retrieves the URL of a Minecraft player's skin texture from Mojang using the player's UUID.
     *
     * @param uuid The UUID of the player whose skin texture URL is to be retrieved.
     * @return A CompletableFuture that resolves to a string representing the URL of the player's skin texture, or null if an error occurs or the texture is not found.
     */
    public CompletableFuture<String> getSkinURL(String uuid) {
        CompletableFuture<String> future = new CompletableFuture<>();
        scheduler.schedule(() -> {
            HttpURLConnection connection = null;
            try {
            	URI uri = URI.create(MOJANG_PROFILE_API_URL + uuid);
                URL url = uri.toURL();
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);

                if (connection.getResponseCode() == 200) {
                    try (InputStreamReader reader = new InputStreamReader(connection.getInputStream())) {
                        JsonObject response = JsonParser.parseReader(reader).getAsJsonObject();
                        JsonObject properties = response.getAsJsonArray("properties").get(0).getAsJsonObject();
                        String value = properties.get("value").getAsString();
                        String decodedValue = new String(Base64.getDecoder().decode(value));
                        JsonObject textureProperty = JsonParser.parseString(decodedValue).getAsJsonObject();
                        future.complete(textureProperty.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString());
                    }
                }

            } catch (Exception e) {
                instance.getLogger().warning("Failed to fetch skin URL from Mojang API: " + e.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        }, requestCount++ * RATE_LIMIT, TimeUnit.MILLISECONDS);
        return future;
    }
    
    /**
     * Retrieves the URL of a Minecraft player's skin texture from Mojang using the player's UUID.
     *
     * @param uuid The UUID of the player whose skin texture URL is to be retrieved.
     * @return A String representing the URL of the player's skin texture, or null if an error occurs or the texture is not found.
     */
    public String getSkinURLWithoutDelay(String uuid) {
        HttpURLConnection connection = null;
        try {
        	URI uri = URI.create(MOJANG_PROFILE_API_URL + uuid);
            URL url = uri.toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            if (connection.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(connection.getInputStream())) {
                    JsonObject response = JsonParser.parseReader(reader).getAsJsonObject();
                    JsonObject properties = response.getAsJsonArray("properties").get(0).getAsJsonObject();
                    String value = properties.get("value").getAsString();
                    String decodedValue = new String(Base64.getDecoder().decode(value));
                    JsonObject textureProperty = JsonParser.parseString(decodedValue).getAsJsonObject();
                    return textureProperty.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
                }
            }

            return null;

        } catch (Exception e) {
            instance.getLogger().warning("Failed to fetch skin URL without delay: " + e.getMessage());
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /**
     * Retrieves the UUID of a player from Mojang's API using the player's name.
     *
     * @param playerName The name of the player.
     * @return The UUID of the player as a string, or null if an error occurs.
     */
    private String getUUIDFromMojang(String playerName) {
        HttpURLConnection connection = null;
        try {
        	URI uri = URI.create(MOJANG_API_URL + playerName);
            URL url = uri.toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            if (connection.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(connection.getInputStream())) {
                    JsonObject responseJson = JsonParser.parseReader(reader).getAsJsonObject();
                    return addDashesToUUID(responseJson.get("id").getAsString());
                }
            }
        } catch (Exception e) {
            instance.getLogger().warning("Failed to fetch UUID from Mojang API: " + e.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
        return null;
    }
    
    /**
     * Checks whether the given uuid belongs to a Bedrock player.
     * Floodgate builds the Java-side uuid as {@code new UUID(0, xuid)}, so the most
     * significant bits are always 0. This detection does not require Floodgate to be present.
     *
     * @param uuid The player uuid.
     * @return true if the uuid is a Bedrock (Floodgate) uuid, false otherwise.
     */
    public boolean isBedrockPlayer(UUID uuid) {
        return uuid != null && uuid.getMostSignificantBits() == 0L;
    }

    /**
     * Retrieves the skin texture URL of a Bedrock player from the GeyserMC global API.
     * The xuid is the least significant bits of the Floodgate uuid.
     *
     * @param uuid The Bedrock (Floodgate) uuid of the player.
     * @return The skin texture URL, or null if it could not be fetched.
     */
    public String getBedrockSkinURL(UUID uuid) {
        if (uuid == null) return null;
        String xuid = Long.toUnsignedString(uuid.getLeastSignificantBits());
        HttpURLConnection connection = null;
        try {
            URI uri = URI.create(GEYSER_SKIN_API_URL + xuid);
            URL url = uri.toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            if (connection.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(connection.getInputStream())) {
                    JsonObject response = JsonParser.parseReader(reader).getAsJsonObject();
                    if (response.has("value") && !response.get("value").isJsonNull()) {
                        String decodedValue = new String(Base64.getDecoder().decode(response.get("value").getAsString()));
                        JsonObject textureProperty = JsonParser.parseString(decodedValue).getAsJsonObject();
                        return textureProperty.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
                    }
                    if (response.has("texture_id") && !response.get("texture_id").isJsonNull()) {
                        return "http://textures.minecraft.net/texture/" + response.get("texture_id").getAsString();
                    }
                }
            }
        } catch (Exception e) {
            instance.getLogger().warning("Failed to fetch Bedrock skin from GeyserMC API: " + e.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
        return null;
    }

    /**
     * Removes the CPlayer instance associated with the given player uuid.
     *
     * @param targetUUID The uuid of the player
     */
    public void removeCPlayer(UUID targetUUID) {
        players.remove(targetUUID);
    }
    
    /**
     * Gets the CPlayer instance associated with the given player uuid.
     * 
     * @param targetUUID The uuid of the player
     * @return The CPlayer instance, or null if not found
     */
    public CPlayer getCPlayer(UUID targetUUID) {
        return players.computeIfAbsent(targetUUID, k -> {
            Player p = Bukkit.getPlayer(targetUUID);
            if (p == null) return null;
            return new CPlayer(p, targetUUID, instance.getMain().getPlayerClaimsCount(targetUUID), instance);
        });
    }
    
    /**
     * Gets the player name associated with the given player uuid.
     * 
     * @param targetUUID The uuid of the player
     * @return The player name
     */
    public String getPlayerName(UUID targetUUID) {
        String name = playersName.get(targetUUID);
        return name == null ? Bukkit.getOfflinePlayer(targetUUID).getName() : name;
    }
    
    /**
     * Gets the player UUID associated with the given player name, case-insensitively.
     *
     * @param targetName The name of the player.
     * @return The player's UUID, or null if not found.
     */
    public UUID getPlayerUUID(String targetName) {
        if (targetName == null) return null;

        UUID uuid = playersUUIDLower.get(targetName.toLowerCase(Locale.ROOT));

        return uuid != null ? uuid : Bukkit.getOfflinePlayer(targetName).getUniqueId();
    }
    
    /**
     * Sets the configuration settings for all players.
     * 
     * @param p A map of player names to their configuration settings
     */
    public void setPlayersConfigSettings(Map<UUID, Map<String, Double>> p) {
        playersConfigSettings = p;
    }
    
    /**
     * Update a player setting ("players" in config.yml)
     * 
     * @param playerId The UUID of player
     * @param key The key of the setting
     * @param value The value of the setting
     */
    public void updatePlayerConfigSettings(UUID playerId, String key, Double value) {
    	playersConfigSettings.computeIfAbsent(playerId, k -> new HashMap<>()).put(key, value);
    }
    
    /**
     * Checks if a player can add a member to their claim.
     * 
     * @param player The player
     * @param claim The claim
     * @return True if the player can add a member, false otherwise
     */
    public boolean canAddMember(Player player, Claim claim) {
        if (player.hasPermission("scs.admin")) return true;
        CPlayer cPlayer = players.get(player.getUniqueId());
        if (cPlayer == null) return false;
        // max-members counts the players added, not the owner (who is stored among the members)
        return MemberLimit.canAddOne(claim.getMembers(), claim.getUUID(), cPlayer.getMaxMembers());
    }
    
    /**
     * Checks if a player has a specific permission.
     * 
     * @param player The player
     * @param perm The permission to check
     * @return True if the player has the permission, false otherwise
     */
    public boolean checkPermPlayer(Player player, String perm) {
    	return player.hasPermission("scs.admin") ? true : player.hasPermission(perm);
    }
    
    /**
     * Activates fly mode for the player.
     * 
     * @param player The player
     */
    public void activePlayerFly(Player player) {
        CPlayer cPlayer = players.get(player.getUniqueId());
        if (cPlayer == null) return;
        if (!player.getAllowFlight()) {
            player.setAllowFlight(true);
        }
        player.setFlying(true);
        cPlayer.setClaimFly(true);
    }
    
    /**
     * Removes fly mode from the player.
     * 
     * @param player The player
     */
    public void removePlayerFly(Player player) {
        CPlayer cPlayer = players.get(player.getUniqueId());
        if (cPlayer == null) return;
        if (cPlayer.getClaimFly()) {
        	GameMode pMode = player.getGameMode();
        	if(pMode.equals(GameMode.ADVENTURE) || pMode.equals(GameMode.SURVIVAL)) {
                player.setFlying(false);
                player.setAllowFlight(false);
        	}
            cPlayer.setClaimFly(false);
        }
    }
    
    /**
     * Returns the player config from "players" section in config.yml
     * 
     * @param uuid The target uuid
     * @return The player config
     */
    public Map<String,Double> getPlayerConfig(UUID uuid){
    	return playersConfigSettings.get(uuid);
    }
    
    /**
     * Sets the permissions of a player when he joins the server.
     * 
     * @param player The player
     */
    public void addPlayerPermSetting(Player player) {
        UUID playerId = player.getUniqueId();
        players.put(playerId, new CPlayer(player, playerId, instance.getMain().getPlayerClaimsCount(playerId),instance));
    }
}
