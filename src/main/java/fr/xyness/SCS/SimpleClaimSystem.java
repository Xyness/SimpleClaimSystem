package fr.xyness.SCS;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.dynmap.DynmapAPI;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerSet;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import de.bluecolored.bluemap.api.BlueMapAPI;

import fr.xyness.SCS.Commands.*;
import fr.xyness.SCS.Config.ClaimGuis;
import fr.xyness.SCS.Config.ClaimLanguage;
import fr.xyness.SCS.Config.ClaimPurge;
import fr.xyness.SCS.Config.ClaimSettings;
import fr.xyness.SCS.Listeners.*;
import fr.xyness.SCS.Support.*;
import fr.xyness.SCS.Types.WorldMode;
import net.md_5.bungee.api.ChatColor;

/**
 * Main class to enable SimpleClaimSystem
 * This class provides some useful methods
 */
public class SimpleClaimSystem extends JavaPlugin {

    /** Instance of ClaimDynmap for dynmap integration */
    private ClaimDynmap dynmapInstance;
    
    /** Instance of ClaimBluemap for Bluemap integration */
    private ClaimBluemap bluemapInstance;
    
    /** Instance of ClaimPl3xMap for Pl3xmap integration */
    private ClaimPl3xMap pl3xmapInstance;
    
    /** Instance of ClaimWorldguard for WorldGuard integration */
    private ClaimWorldGuard claimWorldguardInstance;
    
    /** Instance of ClaimVault for Vault integration */
    private ClaimVault claimVaultInstance;
    
    /** Instance of ClaimbStats for bStats integration */
    private ClaimbStats bStatsInstance;
    
    /** Instance of ClaimMain for claim data */
    private ClaimMain claimInstance;
    
    /** Instance of ClaimGuis for claim gui data */
    private ClaimGuis claimGuisInstance;
    
    /** Instance of ClaimSettings for plugin settings */
    private ClaimSettings claimSettingsInstance;
    
    /** Instance of ClaimLanguage for custom messages */
    private ClaimLanguage claimLanguageInstance;
    
    /** Instance of ClaimPurge for purge system */
    private ClaimPurge claimPurgeInstance;
    
    /** Instance of CPlayerMain for players data */
    private CPlayerMain cPlayerMainInstance;
    
    /** Instance of ClaimBossBar for players bossbar */
    private ClaimBossBar claimBossBarInstance;
    
    /** Instance of SimpleClaimSystem for useful methods */
    private SimpleClaimSystem instance;
    
    /** The version of the plugin */
    private String Version = "1.13.2";
    
    /** Data source for database connections */
    private HikariDataSource dataSource;
    
    /** Whether the server is using Folia */
    private boolean isFolia = false;
    
    /** Whether the server is using Paper/Purpur */
    private boolean isPaper = false;
    
    /** Minecraft version */
    private String minecraftVersion;
    
    /** Whether an update is available for the plugin */
    private boolean isUpdateAvailable;
    
    /** The update message */
    private String updateMessage;
    
    /** Console sender */
    private ConsoleCommandSender logger = Bukkit.getConsoleSender();

    /**
     * Called when the plugin is enabled.
     */
    @Override
    public void onEnable() {

        this.instance = this;

        if (loadConfig(false, Bukkit.getConsoleSender())) {
            info(" ");
            info(ChatColor.GREEN + "Successfully enabled!" + ChatColor.GRAY + " | By Xyness");
            info(ChatColor.GRAY + "Wiki: " + ChatColor.WHITE + "https://xyness.gitbook.io/simpleclaimsystem");
            info(ChatColor.GRAY + "Discord: " + ChatColor.WHITE + "https://discord.gg/6sRTGprM95");
            info(" ");
        } else {
            Bukkit.getServer().getPluginManager().disablePlugin(this);
        }
    }
    
    /**
     * Called when the plugin is disabled.
     */
    @Override
    public void onDisable() {
        if (dataSource != null) {
            dataSource.close();
        }


        Bukkit.getOnlinePlayers().forEach(p -> claimBossBarInstance.disableBossBar(p));
        info(" ");
        info(ChatColor.GOLD + "  " + ChatColor.BOLD + "SimpleClaimSystem V2" + ChatColor.RESET + ChatColor.YELLOW + " - Premium Edition");
        info(ChatColor.GRAY + "  Unlock advanced features, priority support & more.");
        info(ChatColor.GRAY + "  " + ChatColor.UNDERLINE + "https://builtbybit.com/resources/simpleclaimsystem-v2.92437/");
        info(" ");
        getLogger().info("SimpleClaimSystem disabled.");
    }

    /**
     * Called when the plugin is loaded (only for WorldGuard support).
     */
    @Override
    public void onLoad() {
        info(" ");
        info(ChatColor.GOLD + "  " + ChatColor.BOLD + "SimpleClaimSystem V2" + ChatColor.RESET + ChatColor.YELLOW + " - Premium Edition");
        info(ChatColor.GRAY + "  Unlock advanced features, priority support & more.");
        info(ChatColor.GRAY + "  " + ChatColor.UNDERLINE + "https://builtbybit.com/resources/simpleclaimsystem-v2.92437/");
        info(" ");
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") != null) {
        	claimWorldguardInstance = new ClaimWorldGuard();
            claimWorldguardInstance.registerCustomFlag();
        }
    }

    /**
     * Loads or reloads the plugin configuration.
     *
     * @param reload Whether to reload the configuration.
     * @param sender The command sender to receive status messages.
     * @return True if the configuration was loaded successfully, false otherwise.
     */
    public boolean loadConfig(boolean reload, CommandSender sender) {
    	
    	boolean[] status = {true};
    	
    	Runnable reloadTask = () -> {
    		
            if (reload) {
            	sender.sendMessage(getLanguage().getMessage("reload-attempt"));
            	info("==========================================================================");
            }
            
            // Save and reload config
            saveDefaultConfig();
            reloadConfig();
            
        	// Startup banner
            String title = "  SimpleClaimSystem v" + Version;
            int boxWidth = 41;
            String padding = " ".repeat(Math.max(1, boxWidth - title.length()));
            info(" ");
            info(ChatColor.DARK_AQUA + "  ┌" + "─".repeat(boxWidth) + "┐");
            info(ChatColor.DARK_AQUA + "  │" + ChatColor.AQUA + title + ChatColor.DARK_AQUA + padding + "│");
            info(ChatColor.DARK_AQUA + "  │" + ChatColor.GRAY + "  Server: " + ChatColor.WHITE + Bukkit.getVersion() + ChatColor.DARK_AQUA);
            if(getConfig().getBoolean("check-for-updates")) {
            	info(ChatColor.DARK_AQUA + "  │" + ChatColor.GRAY + "  " + checkForUpdates());
            }
            info(ChatColor.DARK_AQUA + "  └" + "─".repeat(boxWidth) + "┘");
            info(" ");
            
            // Unregister all handlers
            if(reload) {
                HandlerList.unregisterAll(this);
                claimInstance.clearAll();
                claimSettingsInstance.clearAll();
                cPlayerMainInstance.clearAll();
                claimBossBarInstance.clearAll();
            } else {
            	claimInstance = new ClaimMain(this);
            	claimGuisInstance = new ClaimGuis(this);
            	claimSettingsInstance = new ClaimSettings();
            	cPlayerMainInstance = new CPlayerMain(this);
            	claimLanguageInstance = new ClaimLanguage(this);
            	claimBossBarInstance = new ClaimBossBar(this);
            	bStatsInstance = new ClaimbStats();
            	bStatsInstance.enableMetrics(this);
            }
            
            // Update config if necessary
            updateConfigWithDefaults();
            // Check Folia
            checkFolia();
            // Check Paper
            checkPaper();
            // Check version of Minecraft
            checkMinecraftVersion();
            
            // Check GriefPrevention
            if (Bukkit.getPluginManager().getPlugin("GriefPrevention") != null) {
                claimSettingsInstance.addSetting("griefprevention", "true");
            } else {
                claimSettingsInstance.addSetting("griefprevention", "false");
            }
            
            // Check PlaceholderAPI
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                claimSettingsInstance.addSetting("placeholderapi", "true");
                if(!reload) new ClaimPlaceholdersExpansion(this).register();
            } else {
                claimSettingsInstance.addSetting("placeholderapi", "false");
            }
            
            // Check WorldGuard
            if (Bukkit.getPluginManager().getPlugin("WorldGuard") != null) {
                claimSettingsInstance.addSetting("worldguard", "true");
            } else {
                claimSettingsInstance.addSetting("worldguard", "false");
            }
            
            // Check Vault
            boolean[] check_vault = {false};
            if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            	claimVaultInstance = new ClaimVault();
                if (claimVaultInstance.setupEconomy()) {
                    claimSettingsInstance.addSetting("vault", "true");
                    check_vault[0] = true;
                } else {
                    claimSettingsInstance.addSetting("vault", "false");
                }
            } else {
                claimSettingsInstance.addSetting("vault", "false");
            }
            
            // Check Floodgate
            Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
            if (floodgate != null) {
                claimSettingsInstance.addSetting("floodgate", "true");
            } else {
                claimSettingsInstance.addSetting("floodgate", "false");
            }
            
            // Check Dynmap
            Plugin dynmap = Bukkit.getPluginManager().getPlugin("dynmap");
            if (dynmap != null) {
                claimSettingsInstance.addSetting("dynmap", "true");
            } else {
                claimSettingsInstance.addSetting("dynmap", "false");
            }
            
            // Check Bluemap
            Plugin bluemap = Bukkit.getPluginManager().getPlugin("bluemap");
            if (bluemap != null) {
                claimSettingsInstance.addSetting("bluemap", "true");
            } else {
                claimSettingsInstance.addSetting("bluemap", "false");
            }
            
            // Check Pl3xmap
            Plugin pl3xmap = Bukkit.getPluginManager().getPlugin("pl3xmap");
            if (pl3xmap != null) {
                claimSettingsInstance.addSetting("pl3xmap", "true");
            } else {
                claimSettingsInstance.addSetting("pl3xmap", "false");
            }

            // Check "langs" folder
            File dossier = new File(getDataFolder(), "langs");
            if (!dossier.exists()) {
                dossier.mkdirs();
            }
            
            // Add update settings
            claimSettingsInstance.addSetting("check-for-updates", getConfig().getString("check-for-updates"));
            claimSettingsInstance.addSetting("updates-notifications", getConfig().getString("updates-notifications"));
            
            // Check default language file for additions
            checkAndSaveResource("langs/en_US.yml");
            updateLangFileWithMissingKeys("en_US.yml");
            
            // Check custom language file
            String lang = getConfig().getString("lang");
            File custom = new File(getDataFolder() + File.separator + "langs", lang);
            if (!custom.exists()) {
                info(ChatColor.RED + "File '" + lang + "' not found, using en_US.yml");
                lang = "en_US.yml";
            } else {
                updateLangFileWithMissingKeys(lang);
            }
            claimSettingsInstance.addSetting("lang", lang);
            
            // Load selected language file
            File lang_final = new File(getDataFolder() + File.separator + "langs", lang);
            FileConfiguration config = YamlConfiguration.loadConfiguration(lang_final);
            Map<String, String> messages = new HashMap<>();
            for (String key : config.getKeys(false)) {
                if (key.equals("help-command")) {
                    ConfigurationSection configHelp = config.getConfigurationSection("help-command");
                    for (String help : configHelp.getKeys(false)) {
                        messages.put("help-command." + help, configHelp.getString(help));
                    }
                    continue;
                }
                String value = config.getString(key);
                messages.put(key, value);
            }
            claimLanguageInstance.setLanguage(messages);
            
            // Add default settings (before loading DB)
            Map<String,LinkedHashMap<String, Boolean>> defaultSettings = new HashMap<>();
            LinkedHashMap<String, Boolean> v = new LinkedHashMap<>();
            ConfigurationSection statusSettings = getConfig().getConfigurationSection("default-values-settings");
            for (String key : statusSettings.getKeys(false)) {
            	ConfigurationSection statusSettingsSub = statusSettings.getConfigurationSection(key);
            	v = new LinkedHashMap<>();
            	for (String subkey : statusSettingsSub.getKeys(false)) {
            		v.put(subkey, statusSettingsSub.getBoolean(subkey));
            	}
            	defaultSettings.put(key.toLowerCase(), v);
            }
            claimSettingsInstance.setDefaultValues(defaultSettings);
            
            // Load guis
            loadGuis();
            
            // Check database
            String configC = getConfig().getString("database");
            if (configC.equalsIgnoreCase("true")) {
                // Create data source
                HikariConfig configH = new HikariConfig();
                configH.setJdbcUrl("jdbc:mysql://" + getConfig().getString("database-settings.hostname") + ":" + getConfig().getString("database-settings.port") + "/" + getConfig().getString("database-settings.database_name"));
                configH.setUsername(getConfig().getString("database-settings.username"));
                configH.setPassword(getConfig().getString("database-settings.password"));
                configH.addDataSourceProperty("cachePrepStmts", "true");
                configH.addDataSourceProperty("prepStmtCacheSize", "250");
                configH.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
                configH.addDataSourceProperty("useServerPrepStmts", "true");
                configH.setPoolName("MySQL");
                configH.setMaximumPoolSize(10);
                configH.setMinimumIdle(2);
                configH.setIdleTimeout(60000);
                configH.setMaxLifetime(600000);
                dataSource = new HikariDataSource(configH);
                try (Connection connection = dataSource.getConnection()) {
                    info("Database connection successful.");
                    try (Statement stmt = connection.createStatement()) {
                    	String sql = "CREATE TABLE IF NOT EXISTS scs_claims_1 ("
                    		    + "id INT AUTO_INCREMENT PRIMARY KEY, "
                    		    + "id_claim INT NOT NULL, "
                    		    + "owner_uuid VARCHAR(36) NOT NULL, "
                    		    + "owner_name VARCHAR(36) NOT NULL, "
                    		    + "claim_name TEXT NOT NULL, "
                    		    + "claim_description TEXT NOT NULL, "
                    		    + "chunks LONGTEXT NOT NULL, "
                    		    + "world_name TEXT NOT NULL, "
                    		    + "location TEXT NOT NULL, "
                    		    + "members TEXT NOT NULL, "
                    		    + "permissions TEXT NOT NULL, "
                    		    + "for_sale TINYINT(1) NOT NULL DEFAULT 0, "
                    		    + "sale_price DOUBLE NOT NULL DEFAULT 0, "
                    		    + "bans TEXT NOT NULL)";
                    		stmt.executeUpdate(sql);

                    		sql = "CREATE TABLE IF NOT EXISTS scs_players ("
                    		    + "id INT AUTO_INCREMENT PRIMARY KEY, " 
                    		    + "uuid_server VARCHAR(36) NOT NULL UNIQUE, "
                    		    + "uuid_mojang VARCHAR(36) NOT NULL, "
                    		    + "player_name VARCHAR(36) NOT NULL, "
                    		    + "player_head TEXT NOT NULL, "
                    		    + "player_textures TEXT NOT NULL)";
                    		stmt.executeUpdate(sql);
                    		
                    		sql = "UPDATE scs_claims_1 SET owner_uuid = '" + ClaimMain.SERVER_UUID.toString() + "' WHERE owner_uuid = 'none';";
                    		stmt.executeUpdate(sql);
                    } catch (SQLException e) {
                        info(ChatColor.RED + "Error creating tables, using local db.");
                        configC = "false";
                    }
                    
                    DatabaseMetaData metaData = connection.getMetaData();
                    try (ResultSet resultSet = metaData.getTables(null, null, "scs_claims", new String[]{"TABLE"})) {
                        if(resultSet.next()) {
                        	claimInstance.convertDistantToNewDistant();
                        }
                    }
                } catch (SQLException e) {
                    info(ChatColor.RED + "Error connecting to database, using local db.");
                    configC = "false";
                }
            }
            if (configC.equals("false")) {
                HikariConfig configH = new HikariConfig();
                configH.setJdbcUrl("jdbc:sqlite:plugins/SimpleClaimSystem/storage.db");
                configH.addDataSourceProperty("cachePrepStmts", "true");
                configH.addDataSourceProperty("prepStmtCacheSize", "250");
                configH.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
                configH.setPoolName("SQLitePool");
                configH.setMaximumPoolSize(10);
                configH.setMinimumIdle(2);
                configH.setIdleTimeout(60000);
                configH.setMaxLifetime(600000);
                dataSource = new HikariDataSource(configH);
                try (Connection connection = dataSource.getConnection()) {
                    try (Statement stmt = connection.createStatement()) {
                        String sql = "CREATE TABLE IF NOT EXISTS scs_claims_1 " +
                                "(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    		    "id_claim INT NOT NULL, " +
                    		    "owner_uuid VARCHAR(36) NOT NULL, " +
                    		    "owner_name VARCHAR(36) NOT NULL, " +
                    		    "claim_name VARCHAR(255) NOT NULL, " +
                    		    "claim_description TEXT NOT NULL, " +
                    		    "chunks TEXT NOT NULL, " +
                    		    "world_name TEXT NOT NULL, " +
                    		    "location TEXT NOT NULL, " +
                    		    "members TEXT NOT NULL, " +
                    		    "permissions TEXT NOT NULL, " +
                    		    "for_sale TINYINT(1) NOT NULL DEFAULT 0, " +
                    		    "sale_price DOUBLE NOT NULL DEFAULT 0, " +
                    		    "bans TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                    	sql = "CREATE TABLE IF NOT EXISTS scs_players " +
                    		    "(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    		    "uuid_server VARCHAR(36) NOT NULL UNIQUE, " +
                    		    "uuid_mojang VARCHAR(36) NOT NULL, " + 
                    		    "player_name VARCHAR(36) NOT NULL, " +
                    		    "player_head TEXT NOT NULL, " +
                    		    "player_textures TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                		sql = "UPDATE scs_claims_1 SET owner_uuid = '" + ClaimMain.SERVER_UUID.toString() + "' WHERE owner_uuid = 'none';";
                		stmt.executeUpdate(sql);
                    } catch (SQLException e) {
                        info(ChatColor.RED + "Error creating tables, disabling plugin");
                        status[0] = false;
                        return;
                    }
                    
                } catch (SQLException e) {
                    info(ChatColor.RED + "Error creating tables, disabling plugin");
                    status[0] = false;
                    return;
                }
                
                // Check new DB
                String databasePath = "plugins/SimpleClaimSystem/claims.db";
                File databaseFile = new File(databasePath);

                if (databaseFile.exists()) {
                	claimInstance.convertLocalToNewLocal();
                }
            }
            claimSettingsInstance.addSetting("database", configC);
            
            // Auto-purge settings
            configC = getConfig().getString("auto-purge");
            claimSettingsInstance.addSetting("auto-purge", configC);
            if (configC.equals("true")) {
                configC = getConfig().getString("auto-purge-checking");
                claimSettingsInstance.addSetting("auto-purge-checking", configC);
                try {
                    int minutes = Integer.parseInt(configC);
                    if (minutes < 1) {
                        info(ChatColor.RED + "'auto-purge-checking' must be a correct number (integer and > 0). Using default value.");
                        minutes = 60;
                    }
                    configC = getConfig().getString("auto-purge-time-without-login");
                    claimSettingsInstance.addSetting("auto-purge-time-without-login", configC);
                    claimPurgeInstance = new ClaimPurge(this);
                    claimPurgeInstance.startPurge(minutes, configC);
                } catch (NumberFormatException e) {
                    info(ChatColor.RED + "'auto-purge-checking' must be a correct number (integer and > 0). Using default value.");
                    int minutes = 60;
                    configC = getConfig().getString("auto-purge-time-without-login");
                    claimSettingsInstance.addSetting("auto-purge-time-without-login", configC);
                    claimPurgeInstance = new ClaimPurge(this);
                    claimPurgeInstance.startPurge(minutes, configC);
                }
            } else {
            	if(claimPurgeInstance != null) {
            		claimPurgeInstance.stopPurge();
            	}
            }
            
            // Aliases settings
            List<String> aliases_claim = getConfig().getStringList("command-aliases.claim");
            List<String> aliases_unclaim = getConfig().getStringList("command-aliases.unclaim");
            List<String> aliases_claims = getConfig().getStringList("command-aliases.claims");
            if (aliases_claim == null) {
                info(ChatColor.RED + "'aliases_claim' is missing in config. Using default value.");
                aliases_claim = new ArrayList<>();
                aliases_claim.add("/territory");
            }
            if (aliases_unclaim == null) {
                info(ChatColor.RED + "'aliases_unclaim' is missing in config. Using default value.");
                aliases_unclaim = new ArrayList<>();
                aliases_unclaim.add("/unterritory");
            }
            if (aliases_claims == null) {
                info(ChatColor.RED + "'aliases_claims' is missing in config. Using default value.");
                aliases_claims = new ArrayList<>();
                aliases_claims.add("/territories");
            }
            for(String command : aliases_claim) {
            	claimSettingsInstance.addAliase(command, "/claim");
            }
            for(String command : aliases_unclaim) {
            	claimSettingsInstance.addAliase(command, "/unclaim");
            }
            for(String command : aliases_claims) {
            	claimSettingsInstance.addAliase(command, "/claims");
            }
            
            // Worlds aliases
            ConfigurationSection worldsAliasesSection = getConfig().getConfigurationSection("world-aliases");
            LinkedHashMap<String, String> worldsAliases = new LinkedHashMap<>();
            for (String key : worldsAliasesSection.getKeys(false)) {
                worldsAliases.put(key, worldsAliasesSection.getString(key));
            }
            claimSettingsInstance.setWorldAliases(worldsAliases);
            
            // Add Dynmap settings
            configC = getConfig().getString("dynmap");
            if(configC.equalsIgnoreCase("true") && claimSettingsInstance.getBooleanSetting("dynmap")) {
                if (reload && dynmapInstance != null) {
                    dynmapInstance.clearMarkers();
                } else if (!reload) {
                    DynmapAPI dynmapAPI = (DynmapAPI) dynmap;
                    MarkerAPI markerAPI = dynmapAPI.getMarkerAPI();
                    if (markerAPI != null) {
                        MarkerSet markerSet = markerAPI.getMarkerSet("SimpleClaimSystem");
                        if (markerSet == null) {
                            markerSet = markerAPI.createMarkerSet("SimpleClaimSystem", "Claims", null, false);
                        }
                        dynmapInstance = new ClaimDynmap(markerSet, this);
                    } else {
                        claimSettingsInstance.addSetting("dynmap", "false");
                    }
                }
            } else {
            	claimSettingsInstance.addSetting("dynmap", "false");
            }
            claimSettingsInstance.addSetting("dynmap-claim-border-color", getConfig().getString("dynmap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("dynmap-claim-fill-color", getConfig().getString("dynmap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("dynmap-claim-opacity", String.valueOf(getConfig().getDouble("dynmap-settings.claim-opacity")));
            claimSettingsInstance.addSetting("dynmap-claim-hover-text", getConfig().getString("dynmap-settings.claim-hover-text"));

            // Add Bluemap settings
            configC = getConfig().getString("bluemap");
            if(configC.equalsIgnoreCase("true") && claimSettingsInstance.getBooleanSetting("bluemap")) {
                if (reload && bluemapInstance != null) {
                    bluemapInstance.clearMarkers();
                    bluemapInstance.initMarkerSets();
                } else if (!reload) {
                    Optional<BlueMapAPI> apiO = BlueMapAPI.getInstance();
                    if(apiO.isPresent()) {
                    	bluemapInstance = new ClaimBluemap(apiO.get(),this);
                    } else {
                    	BlueMapAPI.onEnable(task -> {
                    		Optional<BlueMapAPI> apiCheck = BlueMapAPI.getInstance();
                    		if(apiCheck.isPresent()) {
                    			claimSettingsInstance.addSetting("bluemap", "true");
                    			bluemapInstance = new ClaimBluemap(apiCheck.get(),this);
                    			bluemapInstance.load();
                    		}
                    	});
                    	claimSettingsInstance.addSetting("bluemap", "false");
                    }
                }
            } else {
            	claimSettingsInstance.addSetting("bluemap", "false");
            }
            claimSettingsInstance.addSetting("bluemap-claim-border-color", getConfig().getString("bluemap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("bluemap-claim-fill-color", getConfig().getString("bluemap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("bluemap-claim-opacity", getConfig().getString("bluemap-settings.claim-opacity"));
            claimSettingsInstance.addSetting("bluemap-claim-hover-text", getConfig().getString("bluemap-settings.claim-hover-text"));

            // Add Pl3xmap settings
            configC = getConfig().getString("pl3xmap");
            if(configC.equalsIgnoreCase("true") && claimSettingsInstance.getBooleanSetting("pl3xmap")) {
                if (reload && pl3xmapInstance != null) {
                    pl3xmapInstance.clearMarkers();
                } else if (!reload) {
                    try {
                        pl3xmapInstance = new ClaimPl3xMap(this);
                    } catch (Throwable t) {
                        claimSettingsInstance.addSetting("pl3xmap", "false");
                    }
                }
            } else {
            	claimSettingsInstance.addSetting("pl3xmap", "false");
            }
            claimSettingsInstance.addSetting("pl3xmap-claim-border-color", getConfig().getString("pl3xmap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("pl3xmap-claim-fill-color", getConfig().getString("pl3xmap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("pl3xmap-claim-hover-text", getConfig().getString("pl3xmap-settings.claim-hover-text"));
            claimSettingsInstance.addSetting("pl3xmap-claim-opacity", getConfig().getString("pl3xmap-settings.claim-opacity", "128"));
            
            // Add the message type for protection
            configC = getConfig().getString("protection-message");
            if (configC.equalsIgnoreCase("action_bar") || 
                    configC.equalsIgnoreCase("title") ||
                    configC.equalsIgnoreCase("subtitle") ||
                    configC.equalsIgnoreCase("chat") ||
                    configC.equalsIgnoreCase("bossbar")) {
                claimSettingsInstance.addSetting("protection-message", configC);
            } else {
                info(ChatColor.RED + "'protection-message' must be 'ACTION_BAR', 'TITLE', 'SUBTITLE', 'CHAT' or 'BOSSBAR'. Using default value.");
                claimSettingsInstance.addSetting("protection-message", "ACTION_BAR");
            }
            
            // Claims mode
            ConfigurationSection worldsSection = getConfig().getConfigurationSection("claims-worlds-mode");
            LinkedHashMap<String, WorldMode> worlds = new LinkedHashMap<>();
            for (String key : worldsSection.getKeys(false)) {
            	WorldMode mode;
            	try {
                	mode = WorldMode.valueOf(worldsSection.getString(key));
                	if(mode == null) {
                        info(ChatColor.RED + "Invalid world mode for '"+key+"', using default mode.");
                        mode = WorldMode.SURVIVAL;
                	}
                } catch (IllegalArgumentException e) {
                    info(ChatColor.RED + "Invalid world mode for '"+key+"', using default mode.");
                    mode = WorldMode.SURVIVAL;
                }
                worlds.put(key, mode);
            }
            
            // Check for old disabled worlds setting
            if(getConfig().contains("worlds-disabled")) {
            	List<String> disabledWorlds = getConfig().getStringList("worlds-disabled");
            	for(String world : disabledWorlds) {
            		getConfig().set("claims-worlds-mode."+world, "DISABLED");
            		worlds.put(world, WorldMode.DISABLED);
            	}
            	getConfig().set("worlds-disabled", null);
            }
            claimSettingsInstance.setWorlds(worlds);
            
            // Check the keep chunks loaded
            claimSettingsInstance.addSetting("keep-chunks-loaded", getConfig().getString("keep-chunks-loaded"));
            
            // Check the max length of the claim name
            claimSettingsInstance.addSetting("max-length-claim-name", getConfig().getString("max-length-claim-name"));
            
            // Check the max length of the claim description
            claimSettingsInstance.addSetting("max-length-claim-description", getConfig().getString("max-length-claim-description"));
            
            // Add invitations system setting
            claimSettingsInstance.addSetting("claim-invitations-system", getConfig().getString("claim-invitations-system"));
            
            // Add invitation expiration delay setting
            claimSettingsInstance.addSetting("claim-invitation-expiration-delay", getConfig().getString("claim-invitation-expiration-delay"));
            
            // Add confirmation check setting
            claimSettingsInstance.addSetting("claim-confirmation", getConfig().getString("claim-confirmation"));
            
            // Add claim particles setting
            claimSettingsInstance.addSetting("claim-particles", getConfig().getString("claim-particles"));
            
            // Add claim particles not enter setting
            claimSettingsInstance.addSetting("claim-particles-not-enter", getConfig().getString("claim-particles-not-enter"));
            
            // Add claim fly disabled on damage setting
            claimSettingsInstance.addSetting("claim-fly-disabled-on-damage", getConfig().getString("claim-fly-disabled-on-damage"));
            
            // Add claim fly message setting
            claimSettingsInstance.addSetting("claim-fly-message-auto-fly", getConfig().getString("claim-fly-message-auto-fly"));
            
            // Check if enter/leave messages in a claim in the action bar are enabled
            claimSettingsInstance.addSetting("enter-leave-messages", getConfig().getString("enter-leave-messages"));
            
            // Check if enter/leave messages in a claim in the title/subtitle are enabled
            claimSettingsInstance.addSetting("enter-leave-title-messages", getConfig().getString("enter-leave-title-messages"));
            
            // Check if enter/leave messages in a claim in the chat are enabled
            claimSettingsInstance.addSetting("enter-leave-chat-messages", getConfig().getString("enter-leave-chat-messages"));
            
            // Check if claims where Visitors is false are displayed in the /claims GUI
            claimSettingsInstance.addSetting("claims-visitors-off-visible", getConfig().getString("claims-visitors-off-visible"));
            
            // Check claim fly disabled or not for Folia
            if(isFolia) {
            	info(ChatColor.RED + "'/claim fly' command disabled because the server is running on Folia.");
            }
            
            // Check where the auto-map is sent
            configC = getConfig().getString("map-type").toLowerCase();
            if(configC.equals("scoreboard") && isFolia) {
            	info(ChatColor.RED + "'map-type' set to 'CHAT' because the server is running on Folia.");
            	configC = "chat";
            }
            claimSettingsInstance.addSetting("map-type", configC);
            
            // Add economy settings
            if (check_vault[0]) {
                claimSettingsInstance.addSetting("economy", getConfig().getString("economy"));
                claimSettingsInstance.addSetting("max-sell-price", getConfig().getString("max-sell-price"));
                claimSettingsInstance.addSetting("claim-cost", getConfig().getString("claim-cost"));
                claimSettingsInstance.addSetting("claim-cost-multiplier", getConfig().getString("claim-cost-multiplier"));
                claimSettingsInstance.addSetting("chunk-cost", getConfig().getString("chunk-cost"));
                claimSettingsInstance.addSetting("chunk-cost-multiplier", getConfig().getString("chunk-cost-multiplier"));
                claimSettingsInstance.addSetting("use-formatted-number", getConfig().getString("use-formatted-number"));
            } else {
                claimSettingsInstance.addSetting("economy", "false");
            }
            
            // Add announce sale settings
            claimSettingsInstance.addSetting("announce-sale.bossbar", getConfig().getString("announce-sale.bossbar"));
            String barColor = getConfig().getString("announce-sale.bossbar-settings.color").toUpperCase();
            try {
            	BarColor color = BarColor.valueOf(barColor);
            	if(color == null) {
                    info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
                    barColor = "YELLOW";
            	}
            } catch (IllegalArgumentException e) {
                info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
                barColor = "YELLOW";
            }
            String barStyle = getConfig().getString("announce-sale.bossbar-settings.style").toUpperCase();
            try {
            	BarStyle style = BarStyle.valueOf(barStyle);
            	if(style == null) {
                	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
                	barStyle = "SOLID";
            	}
            } catch (IllegalArgumentException e) {
            	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
            	barStyle = "SOLID";
            }
            claimSettingsInstance.addSetting("announce-sale.bossbar-settings.color", barColor);
            claimSettingsInstance.addSetting("announce-sale.bossbar-settings.style", barStyle);
            claimSettingsInstance.addSetting("announce-sale.chat", getConfig().getString("announce-sale.chat"));
            claimSettingsInstance.addSetting("announce-sale.title", getConfig().getString("announce-sale.title"));
            claimSettingsInstance.addSetting("announce-sale.actionbar", getConfig().getString("announce-sale.actionbar"));
            
            // Add bossbar settings
            configC = getConfig().getString("bossbar");
            claimSettingsInstance.addSetting("bossbar", configC);
            // Load bossbar settings
            barColor = getConfig().getString("bossbar-settings.color").toUpperCase();
            try {
            	BarColor color = BarColor.valueOf(barColor);
            	if(color == null) {
                    info(ChatColor.RED + "Invalid bossbar color, using default color YELLOW.");
                    barColor = "YELLOW";
            	}
            } catch (IllegalArgumentException e) {
                info(ChatColor.RED + "Invalid bossbar color, using default color YELLOW.");
                barColor = "YELLOW";
            }
            barStyle = getConfig().getString("bossbar-settings.style").toUpperCase();
            try {
            	BarStyle style = BarStyle.valueOf(barStyle);
            	if(style == null) {
                	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
                	barStyle = "SOLID";
            	}
            } catch (IllegalArgumentException e) {
            	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
            	barStyle = "SOLID";
            }
            claimSettingsInstance.addSetting("bossbar-color", barColor);
            claimSettingsInstance.addSetting("bossbar-style", barStyle);
            
            // Add teleportation delay moving setting
            claimSettingsInstance.addSetting("teleportation-delay-moving", getConfig().getString("teleportation-delay-moving"));
            
            // Expulsion location
            if(getConfig().contains("expulsion-location")) {
            	if (getConfig().getConfigurationSection("expulsion-location").getKeys(false).isEmpty()) {
            		info(ChatColor.RED + "'expulsion-location' : don't forget to set it with /scs setexpulsionlocation.");
            	} else {
	            	World world = Bukkit.getWorld(getConfig().getString("expulsion-location.world"));
	                if (world == null) {
	                	info(ChatColor.RED + "'expulsion-location' : the world is incorrect.");
	                    status[0] = false;
	                    return;
	                }
	                double x = getConfig().getDouble("expulsion-location.x");
	                double y = getConfig().getDouble("expulsion-location.y");
	                double z = getConfig().getDouble("expulsion-location.z");
	                float yaw = (float) getConfig().getDouble("expulsion-location.yaw");
	                float pitch = (float) getConfig().getDouble("expulsion-location.pitch");
	                Location location = new Location(world, x, y, z, yaw, pitch);
	                claimSettingsInstance.setExpulsionLocation(location);
            	}
            }
            
            // Add group settings
            ConfigurationSection groupsSection = getConfig().getConfigurationSection("groups");
            LinkedHashMap<String, String> groups = new LinkedHashMap<>();
            Map<String, Map<String, Double>> groupsSettings = new HashMap<>();
            for (String key : groupsSection.getKeys(false)) {
                if (!key.equalsIgnoreCase("default")) groups.put(key, getConfig().getString("groups." + key + ".permission"));
                Map<String, Double> settings = new HashMap<>();
                settings.put("max-claims", getConfig().getDouble("groups." + key + ".max-claims"));
                settings.put("max-radius-claims", getConfig().getDouble("groups." + key + ".max-radius-claims"));
                settings.put("teleportation-delay", getConfig().getDouble("groups." + key + ".teleportation-delay"));
                settings.put("max-members", getConfig().getDouble("groups." + key + ".max-members"));
                settings.put("claim-cost", getConfig().getDouble("groups." + key + ".claim-cost"));
                settings.put("claim-cost-multiplier", getConfig().getDouble("groups." + key + ".claim-cost-multiplier"));
                settings.put("max-chunks-per-claim", getConfig().getDouble("groups." + key + ".max-chunks-per-claim"));
                settings.put("claim-distance", getConfig().getDouble("groups." + key + ".claim-distance"));
                settings.put("max-chunks-total", getConfig().getDouble("groups." + key + ".max-chunks-total"));
                settings.put("chunk-cost", getConfig().getDouble("groups." + key + ".chunk-cost"));
                settings.put("chunk-cost-multiplier", getConfig().getDouble("groups." + key + ".chunk-cost-multiplier"));
                groupsSettings.put(key, settings);
            }
            claimSettingsInstance.setGroups(groups);
            claimSettingsInstance.setGroupsSettings(groupsSettings);
            
            // Register listener for entering/leaving claims
            getServer().getPluginManager().registerEvents(new ClaimEventsEnterLeave(this), this);
            
            // Register listener for guis
            getServer().getPluginManager().registerEvents(new ClaimGuiEvents(this), this);
            
            // Register other listeners
            if(isFolia) {
            	getServer().getPluginManager().registerEvents(new FoliaClaimEvents(this), this);
            } else if(isPaper) {
            	getServer().getPluginManager().registerEvents(new PaperClaimEvents(this), this);
            } else {
            	getServer().getPluginManager().registerEvents(new SpigotClaimEvents(this), this);
            }
            
            // Add enabled/disabled settings
            v = new LinkedHashMap<>();
            statusSettings = getConfig().getConfigurationSection("status-settings");
            for (String key : statusSettings.getKeys(false)) {
                v.put(key, statusSettings.getBoolean(key));
            }
            claimSettingsInstance.setEnabledSettings(v);
            
            // Add enabled/disabled settings
            v = new LinkedHashMap<>();
            statusSettings = getConfig().getConfigurationSection("permissions-on-SurvivalRequiringClaims");
            for (String key : statusSettings.getKeys(false)) {
                v.put(key, statusSettings.getBoolean(key));
            }
            claimSettingsInstance.setSurvivalRequiringClaimsSettings(v);
            
            // Add blocked items
            claimSettingsInstance.setRestrictedItems(getConfig().getStringList("blocked-items"));
            
            // Add blocked containers
            claimSettingsInstance.setRestrictedContainers(getConfig().getStringList("blocked-interact-blocks"));
            
            // Add blocked entities
            claimSettingsInstance.setRestrictedEntityType(getConfig().getStringList("blocked-entities"));
            
            // Containers and entities decided by what they are too, not only by the lists above
            claimSettingsInstance.setProtectAllContainers(getConfig().getBoolean("protect-all-containers", true));
            claimSettingsInstance.setProtectEntitiesByCategory(getConfig().getBoolean("protect-entities-by-category", true));
            claimSettingsInstance.setIgnoredEntityTypes(getConfig().getStringList("ignored-entities"));
            
            // Add special blocks
            claimSettingsInstance.setSpecialBlocks(getConfig().getStringList("special-blocks"));
            
            // Add ignored break blocks
            claimSettingsInstance.setBreakBlocksIgnore(getConfig().getStringList("ignored-break-blocks"));
            
            // Add ignored place blocks
            claimSettingsInstance.setPlaceBlocksIgnore(getConfig().getStringList("ignored-place-blocks"));
            
            // Register protection listener
            getServer().getPluginManager().registerEvents(new ClaimEvents(this), this);

            // Register copper golem protection
            if (new CopperGolemEvents(this).register()) {
                info("Copper golem protection enabled.");
            }

            // Register commands
            getCommand("claim").setExecutor(new ClaimCommand(this));
            getCommand("unclaim").setExecutor(new UnclaimCommand(this));
            getCommand("scs").setExecutor(new ScsCommand(this));
            getCommand("claims").setExecutor(new ClaimsCommand(this));
            getCommand("protectedarea").setExecutor(new ProtectedAreaCommand(this));
            
            // Save config
            saveConfig();
            reloadConfig();
            
            // Load bossbar default settings
            claimBossBarInstance.loadBossbarSettings();

            // Load claims system
            claimInstance.loadClaims();

            // Load BlueMap markers
            if (bluemapInstance != null && claimSettingsInstance.getBooleanSetting("bluemap")) {
                bluemapInstance.load();
            }

            // Load players
            cPlayerMainInstance.loadPlayers();
            
            // Add player settings
            ConfigurationSection playersSection = getConfig().getConfigurationSection("players");
            Map<UUID, Map<String, Double>> playersSettings = new HashMap<>();
            for (String key : playersSection.getKeys(false)) {
                Map<String, Double> settings = new HashMap<>();
                if (getConfig().isSet("players." + key + ".max-claims")) settings.put("max-claims", getConfig().getDouble("players." + key + ".max-claims"));
                if (getConfig().isSet("players." + key + ".max-radius-claims")) settings.put("max-radius-claims", getConfig().getDouble("players." + key + ".max-radius-claims"));
                if (getConfig().isSet("players." + key + ".teleportation-delay")) settings.put("teleportation-delay", getConfig().getDouble("players." + key + ".teleportation-delay"));
                if (getConfig().isSet("players." + key + ".claim-cost")) settings.put("claim-cost", getConfig().getDouble("players." + key + ".claim-cost"));
                if (getConfig().isSet("players." + key + ".claim-cost-multiplier")) settings.put("claim-cost-multiplier", getConfig().getDouble("players." + key + ".claim-cost-multiplier"));
                if (getConfig().isSet("players." + key + ".max-chunks-per-claim")) settings.put("max-chunks-per-claim", getConfig().getDouble("players." + key + ".max-chunks-per-claim"));
                if (getConfig().isSet("players." + key + ".claim-distance")) settings.put("claim-distance", getConfig().getDouble("players." + key + ".claim-distance"));
                if (getConfig().isSet("players." + key + ".max-chunks-total")) settings.put("max-chunks-total", getConfig().getDouble("players." + key + ".max-chunks-total"));
                if (getConfig().isSet("players." + key + ".chunk-cost")) settings.put("chunk-cost", getConfig().getDouble("players." + key + ".chunk-cost"));
                if (getConfig().isSet("players." + key + ".chunk-cost-multiplier")) settings.put("chunk-cost-multiplier", getConfig().getDouble("players." + key + ".chunk-cost-multiplier"));
                if (!settings.isEmpty()) {
                	UUID uuid = cPlayerMainInstance.getPlayerUUID(key);
                	if(uuid != null) {
                		playersSettings.put(uuid, settings);
                	}
                }
            }
            cPlayerMainInstance.setPlayersConfigSettings(playersSettings);
            
            // Add players setting and active their bossbar (/reload prevention)
            if(isFolia) {
                Bukkit.getOnlinePlayers().forEach(p -> {
                	cPlayerMainInstance.addPlayerPermSetting(p);
                	// On the player's own thread: their chunk is theirs to read there, wherever they went meanwhile.
                	p.getScheduler().run(this, task -> {
                		claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
                	}, null);
                });
            } else {
                Bukkit.getOnlinePlayers().forEach(p -> {
                	cPlayerMainInstance.addPlayerPermSetting(p);
                	claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
                });
            }
            if(reload) {
            	info("==========================================================================");
                if(status[0]) {
                	sender.sendMessage(getLanguage().getMessage("reload-complete"));
                } else {
                	sender.sendMessage(getLanguage().getMessage("reload-not-complete"));
                }
            }
    	};
    	
    	if(reload) {
    		executeAsync(() -> reloadTask.run());
    	} else {
    		reloadTask.run();
    	}
        
        return status[0];
    }
    
    /**
     * Loads or reloads the plugin configuration.
     * 
     * @return True if the configuration was loaded successfully, false otherwise
     */
    public boolean reloadOnlyConfig(CommandSender sender) {
    	
    	boolean[] status = {true};
    	
    	executeAsync(() -> {
    		
    		sender.sendMessage(getLanguage().getMessage("config-reload-attempt"));
    		info("==========================================================================");
    		
    		// Save and reload config
            saveDefaultConfig();
            reloadConfig();
            
            // Clear bossbars
            claimBossBarInstance.clearAll();
            
            // Update config if necessary
            updateConfigWithDefaults();
            // Check Folia
            checkFolia();
            
            // Check Vault
            boolean check_vault = false;
            if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            	claimVaultInstance = new ClaimVault();
                if (claimVaultInstance.setupEconomy()) {
                    claimSettingsInstance.addSetting("vault", "true");
                    check_vault = true;
                } else {
                    claimSettingsInstance.addSetting("vault", "false");
                }
            } else {
                claimSettingsInstance.addSetting("vault", "false");
            }

            // Check "langs" folder
            File dossier = new File(getDataFolder(), "langs");
            if (!dossier.exists()) {
                dossier.mkdirs();
            }
            
            // Add update settings
            claimSettingsInstance.addSetting("check-for-updates", getConfig().getString("check-for-updates"));
            claimSettingsInstance.addSetting("updates-notifications", getConfig().getString("updates-notifications"));
            
            // Check default language file for additions
            checkAndSaveResource("langs/en_US.yml");
            updateLangFileWithMissingKeys("en_US.yml");
            
            // Check custom language file
            String lang = getConfig().getString("lang");
            File custom = new File(getDataFolder() + File.separator + "langs", lang);
            if (!custom.exists()) {
                info(ChatColor.RED + "File '" + lang + "' not found, using en_US.yml");
                lang = "en_US.yml";
            } else {
                updateLangFileWithMissingKeys(lang);
            }
            claimSettingsInstance.addSetting("lang", lang);
            
            // Load selected language file
            File lang_final = new File(getDataFolder() + File.separator + "langs", lang);
            FileConfiguration config = YamlConfiguration.loadConfiguration(lang_final);
            Map<String, String> messages = new HashMap<>();
            for (String key : config.getKeys(false)) {
                if (key.equals("help-command")) {
                    ConfigurationSection configHelp = config.getConfigurationSection("help-command");
                    for (String help : configHelp.getKeys(false)) {
                        messages.put("help-command." + help, configHelp.getString(help));
                    }
                    continue;
                }
                String value = config.getString(key);
                messages.put(key, value);
            }
            claimLanguageInstance.setLanguage(messages);
            
            // Add default settings (before loading DB)
            Map<String,LinkedHashMap<String, Boolean>> defaultSettings = new HashMap<>();
            LinkedHashMap<String, Boolean> v = new LinkedHashMap<>();
            ConfigurationSection statusSettings = getConfig().getConfigurationSection("default-values-settings");
            for (String key : statusSettings.getKeys(false)) {
            	ConfigurationSection statusSettingsSub = statusSettings.getConfigurationSection(key);
            	v = new LinkedHashMap<>();
            	for (String subkey : statusSettingsSub.getKeys(false)) {
            		v.put(subkey, statusSettingsSub.getBoolean(subkey));
            	}
            	defaultSettings.put(key.toLowerCase(), v);
            }
            claimSettingsInstance.setDefaultValues(defaultSettings);
            
            // Check database
            String configC = getConfig().getString("database");
            if (configC.equalsIgnoreCase("true")) {
                // Create data source
                HikariConfig configH = new HikariConfig();
                configH.setJdbcUrl("jdbc:mysql://" + getConfig().getString("database-settings.hostname") + ":" + getConfig().getString("database-settings.port") + "/" + getConfig().getString("database-settings.database_name"));
                configH.setUsername(getConfig().getString("database-settings.username"));
                configH.setPassword(getConfig().getString("database-settings.password"));
                configH.addDataSourceProperty("cachePrepStmts", "true");
                configH.addDataSourceProperty("prepStmtCacheSize", "250");
                configH.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
                configH.addDataSourceProperty("useServerPrepStmts", "true");
                configH.setPoolName("MySQL");
                configH.setMaximumPoolSize(10);
                configH.setMinimumIdle(2);
                configH.setIdleTimeout(60000);
                configH.setMaxLifetime(600000);
                dataSource = new HikariDataSource(configH);
                try (Connection connection = dataSource.getConnection()) {
                    info("Database connection successful.");
                    try (Statement stmt = connection.createStatement()) {
                    	String sql = "CREATE TABLE IF NOT EXISTS scs_claims_1 " +
                    		    "(id INT AUTO_INCREMENT PRIMARY KEY, " +
                    		    "id_claim INT NOT NULL, " +
                    		    "owner_uuid VARCHAR(36) NOT NULL, " +
                    		    "owner_name VARCHAR(36) NOT NULL, " +
                    		    "claim_name VARCHAR(255) NOT NULL, " +
                    		    "claim_description VARCHAR(255) NOT NULL, " +
                    		    "chunks TEXT NOT NULL, " +
                    		    "world_name VARCHAR(255) NOT NULL, " +
                    		    "location VARCHAR(255) NOT NULL, " +
                    		    "members TEXT NOT NULL, " +
                    		    "permissions VARCHAR(510) NOT NULL, " +
                    		    "for_sale TINYINT(1) NOT NULL DEFAULT 0, " +
                    		    "sale_price DOUBLE NOT NULL DEFAULT 0, " +
                    		    "bans TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                    	sql = "CREATE TABLE IF NOT EXISTS scs_players " +
                    		    "(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    		    "uuid_server VARCHAR(36) NOT NULL UNIQUE, " +
                    		    "uuid_mojang VARCHAR(36) NOT NULL, " + 
                    		    "player_name VARCHAR(36) NOT NULL, " +
                    		    "player_head TEXT NOT NULL, " +
                    		    "player_textures TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                    } catch (SQLException e) {
                        info(ChatColor.RED + "Error creating tables, using local db.");
                        configC = "false";
                    }
                    
                    DatabaseMetaData metaData = connection.getMetaData();
                    try (ResultSet resultSet = metaData.getTables(null, null, "scs_claims", new String[]{"TABLE"})) {
                        if(resultSet.next()) {
                        	claimInstance.convertDistantToNewDistant();
                        }
                    }
                } catch (SQLException e) {
                    info(ChatColor.RED + "Error connecting to database, using local db.");
                    configC = "false";
                }
            }
            if (configC.equals("false")) {
                HikariConfig configH = new HikariConfig();
                configH.setJdbcUrl("jdbc:sqlite:plugins/SimpleClaimSystem/storage.db");
                configH.addDataSourceProperty("cachePrepStmts", "true");
                configH.addDataSourceProperty("prepStmtCacheSize", "250");
                configH.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
                configH.setPoolName("SQLitePool");
                configH.setMaximumPoolSize(10);
                configH.setMinimumIdle(2);
                configH.setIdleTimeout(60000);
                configH.setMaxLifetime(600000);
                dataSource = new HikariDataSource(configH);
                try (Connection connection = dataSource.getConnection()) {
                    try (Statement stmt = connection.createStatement()) {
                        String sql = "CREATE TABLE IF NOT EXISTS scs_claims_1 " +
                                "(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    		    "id_claim INT NOT NULL, " +
                    		    "owner_uuid VARCHAR(36) NOT NULL, " +
                    		    "owner_name VARCHAR(36) NOT NULL, " +
                    		    "claim_name VARCHAR(255) NOT NULL, " +
                    		    "claim_description VARCHAR(255) NOT NULL, " +
                    		    "chunks TEXT NOT NULL, " +
                    		    "world_name VARCHAR(255) NOT NULL, " +
                    		    "location VARCHAR(255) NOT NULL, " +
                    		    "members TEXT NOT NULL, " +
                    		    "permissions VARCHAR(510) NOT NULL, " +
                    		    "for_sale TINYINT(1) NOT NULL DEFAULT 0, " +
                    		    "sale_price DOUBLE NOT NULL DEFAULT 0, " +
                    		    "bans TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                    	sql = "CREATE TABLE IF NOT EXISTS scs_players " +
                    		    "(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    		    "uuid_server VARCHAR(36) NOT NULL UNIQUE, " +
                    		    "uuid_mojang VARCHAR(36) NOT NULL, " + 
                    		    "player_name VARCHAR(36) NOT NULL, " +
                    		    "player_head TEXT NOT NULL, " +
                    		    "player_textures TEXT NOT NULL)";
                        stmt.executeUpdate(sql);
                    } catch (SQLException e) {
                        info(ChatColor.RED + "Error creating tables.");
                        status[0] = false;
                        return;
                    }
                    
                } catch (SQLException e) {
                    info(ChatColor.RED + "Error creating tables.");
                    status[0] = false;
                    return;
                }
                
                // Check new DB
                String databasePath = "plugins/SimpleClaimSystem/claims.db";
                File databaseFile = new File(databasePath);

                if (databaseFile.exists()) {
                	claimInstance.convertLocalToNewLocal();
                }
            }
            claimSettingsInstance.addSetting("database", configC);
            
            // Auto-purge settings
            configC = getConfig().getString("auto-purge");
            claimSettingsInstance.addSetting("auto-purge", configC);
            if (configC.equals("true")) {
                configC = getConfig().getString("auto-purge-checking");
                claimSettingsInstance.addSetting("auto-purge-checking", configC);
                try {
                    int minutes = Integer.parseInt(configC);
                    if (minutes < 1) {
                        info(ChatColor.RED + "'auto-purge-checking' must be a correct number (integer and > 0). Using default value.");
                        minutes = 60;
                    }
                    configC = getConfig().getString("auto-purge-time-without-login");
                    claimSettingsInstance.addSetting("auto-purge-time-without-login", configC);
                    claimPurgeInstance = new ClaimPurge(this);
                    claimPurgeInstance.startPurge(minutes, configC);
                } catch (NumberFormatException e) {
                    info(ChatColor.RED + "'auto-purge-checking' must be a correct number (integer and > 0). Using default value.");
                    int minutes = 60;
                    configC = getConfig().getString("auto-purge-time-without-login");
                    claimSettingsInstance.addSetting("auto-purge-time-without-login", configC);
                    claimPurgeInstance = new ClaimPurge(this);
                    claimPurgeInstance.startPurge(minutes, configC);
                }
            } else {
            	if(claimPurgeInstance != null) {
            		claimPurgeInstance.stopPurge();
            	}
            }
            
            // Aliases settings
            List<String> aliases_claim = getConfig().getStringList("command-aliases.claim");
            List<String> aliases_unclaim = getConfig().getStringList("command-aliases.unclaim");
            List<String> aliases_claims = getConfig().getStringList("command-aliases.claims");
            if (aliases_claim == null) {
                info(ChatColor.RED + "'aliases_claim' is missing in config. Using default value.");
                aliases_claim = new ArrayList<>();
                aliases_claim.add("/territory");
            }
            if (aliases_unclaim == null) {
                info(ChatColor.RED + "'aliases_unclaim' is missing in config. Using default value.");
                aliases_unclaim = new ArrayList<>();
                aliases_unclaim.add("/unterritory");
            }
            if (aliases_claims == null) {
                info(ChatColor.RED + "'aliases_claims' is missing in config. Using default value.");
                aliases_claims = new ArrayList<>();
                aliases_claims.add("/territories");
            }
            for(String command : aliases_claim) {
            	claimSettingsInstance.addAliase(command, "/claim");
            }
            for(String command : aliases_unclaim) {
            	claimSettingsInstance.addAliase(command, "/unclaim");
            }
            for(String command : aliases_claims) {
            	claimSettingsInstance.addAliase(command, "/claims");
            }
            
            // Add Dynmap settings
            claimSettingsInstance.addSetting("dynmap-claim-border-color", getConfig().getString("dynmap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("dynmap-claim-fill-color", getConfig().getString("dynmap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("dynmap-claim-opacity", String.valueOf(getConfig().getDouble("dynmap-settings.claim-opacity")));
            claimSettingsInstance.addSetting("dynmap-claim-hover-text", getConfig().getString("dynmap-settings.claim-hover-text"));

            // Add Bluemap settings
            claimSettingsInstance.addSetting("bluemap-claim-border-color", getConfig().getString("bluemap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("bluemap-claim-fill-color", getConfig().getString("bluemap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("bluemap-claim-opacity", getConfig().getString("bluemap-settings.claim-opacity"));
            claimSettingsInstance.addSetting("bluemap-claim-hover-text", getConfig().getString("bluemap-settings.claim-hover-text"));
            
            // Add Pl3xmap settings
            claimSettingsInstance.addSetting("pl3xmap-claim-border-color", getConfig().getString("pl3xmap-settings.claim-border-color"));
            claimSettingsInstance.addSetting("pl3xmap-claim-fill-color", getConfig().getString("pl3xmap-settings.claim-fill-color"));
            claimSettingsInstance.addSetting("pl3xmap-claim-hover-text", getConfig().getString("pl3xmap-settings.claim-hover-text"));
            claimSettingsInstance.addSetting("pl3xmap-claim-opacity", getConfig().getString("pl3xmap-settings.claim-opacity", "128"));
            
            // Add the message type for protection
            configC = getConfig().getString("protection-message");
            if (configC.equalsIgnoreCase("action_bar") || 
                    configC.equalsIgnoreCase("title") ||
                    configC.equalsIgnoreCase("subtitle") ||
                    configC.equalsIgnoreCase("chat") ||
                    configC.equalsIgnoreCase("bossbar")) {
                claimSettingsInstance.addSetting("protection-message", configC);
            } else {
                info(ChatColor.RED + "'protection-message' must be 'ACTION_BAR', 'TITLE', 'SUBTITLE', 'CHAT' or 'BOSSBAR'. Using default value.");
                claimSettingsInstance.addSetting("protection-message", "ACTION_BAR");
            }
            
            // Claims mode
            ConfigurationSection worldsSection = getConfig().getConfigurationSection("claims-worlds-mode");
            LinkedHashMap<String, WorldMode> worlds = new LinkedHashMap<>();
            for (String key : worldsSection.getKeys(false)) {
            	WorldMode mode;
            	try {
                	mode = WorldMode.valueOf(worldsSection.getString(key));
                	if(mode == null) {
                        info(ChatColor.RED + "Invalid world mode for '"+key+"', using default mode.");
                        mode = WorldMode.SURVIVAL;
                	}
                } catch (IllegalArgumentException e) {
                    info(ChatColor.RED + "Invalid world mode for '"+key+"', using default mode.");
                    mode = WorldMode.SURVIVAL;
                }
                worlds.put(key, mode);
            }
            
            // Check for old disabled worlds setting
            if(getConfig().contains("worlds-disabled")) {
            	List<String> disabledWorlds = getConfig().getStringList("worlds-disabled");
            	for(String world : disabledWorlds) {
            		getConfig().set("claims-worlds-mode."+world, "DISABLED");
            		worlds.put(world, WorldMode.DISABLED);
            	}
            	getConfig().set("worlds-disabled", null);
            }
            claimSettingsInstance.setWorlds(worlds);
            
            // Check the keep chunks loaded
            claimSettingsInstance.addSetting("keep-chunks-loaded", getConfig().getString("keep-chunks-loaded"));
            
            // Check the max length of the claim name
            claimSettingsInstance.addSetting("max-length-claim-name", getConfig().getString("max-length-claim-name"));
            
            // Check the max length of the claim description
            claimSettingsInstance.addSetting("max-length-claim-description", getConfig().getString("max-length-claim-description"));
            
            // Add invitations system setting
            claimSettingsInstance.addSetting("claim-invitations-system", getConfig().getString("claim-invitations-system"));
            
            // Add invitation expiration delay setting
            claimSettingsInstance.addSetting("claim-invitation-expiration-delay", getConfig().getString("claim-invitation-expiration-delay"));
            
            // Add confirmation check setting
            claimSettingsInstance.addSetting("claim-confirmation", getConfig().getString("claim-confirmation"));
            
            // Add claim particles setting
            claimSettingsInstance.addSetting("claim-particles", getConfig().getString("claim-particles"));
            
            // Add claim particles not enter setting
            claimSettingsInstance.addSetting("claim-particles-not-enter", getConfig().getString("claim-particles-not-enter"));
            
            // Add claim fly disabled on damage setting
            claimSettingsInstance.addSetting("claim-fly-disabled-on-damage", getConfig().getString("claim-fly-disabled-on-damage"));
            
            // Add claim fly message setting
            claimSettingsInstance.addSetting("claim-fly-message-auto-fly", getConfig().getString("claim-fly-message-auto-fly"));
            
            // Check if enter/leave messages in a claim in the action bar are enabled
            claimSettingsInstance.addSetting("enter-leave-messages", getConfig().getString("enter-leave-messages"));
            
            // Check if enter/leave messages in a claim in the title/subtitle are enabled
            claimSettingsInstance.addSetting("enter-leave-title-messages", getConfig().getString("enter-leave-title-messages"));
            
            // Check if enter/leave messages in a claim in the chat are enabled
            claimSettingsInstance.addSetting("enter-leave-chat-messages", getConfig().getString("enter-leave-chat-messages"));
            
            // Check if claims where Visitors is false are displayed in the /claims GUI
            claimSettingsInstance.addSetting("claims-visitors-off-visible", getConfig().getString("claims-visitors-off-visible"));
            
            // Check claim fly disabled or not for Folia
            if(isFolia) {
            	info(ChatColor.RED + "'/claim fly' command disabled because the server is running on Folia.");
            }
            
            // Check where the auto-map is sent
            configC = getConfig().getString("map-type").toLowerCase();
            if(configC.equals("scoreboard") && isFolia) {
            	info(ChatColor.RED + "'map-type' set to 'CHAT' because the server is running on Folia.");
            	configC = "chat";
            }
            claimSettingsInstance.addSetting("map-type", configC);
            
            // Add economy settings
            if (check_vault) {
                claimSettingsInstance.addSetting("economy", getConfig().getString("economy"));
                claimSettingsInstance.addSetting("max-sell-price", getConfig().getString("max-sell-price"));
                claimSettingsInstance.addSetting("claim-cost", getConfig().getString("claim-cost"));
                claimSettingsInstance.addSetting("claim-cost-multiplier", getConfig().getString("claim-cost-multiplier"));
                claimSettingsInstance.addSetting("chunk-cost", getConfig().getString("chunk-cost"));
                claimSettingsInstance.addSetting("chunk-cost-multiplier", getConfig().getString("chunk-cost-multiplier"));
                claimSettingsInstance.addSetting("use-formatted-number", getConfig().getString("use-formatted-number"));
            } else {
                claimSettingsInstance.addSetting("economy", "false");
            }
            
            // Add announce sale settings
            claimSettingsInstance.addSetting("announce-sale.bossbar", getConfig().getString("announce-sale.bossbar"));
            String barColor = getConfig().getString("announce-sale.bossbar-settings.color").toUpperCase();
            try {
            	BarColor color = BarColor.valueOf(barColor);
            	if(color == null) {
                    info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
                    barColor = "YELLOW";
            	}
            } catch (IllegalArgumentException e) {
                info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
                barColor = "YELLOW";
            }
            String barStyle = getConfig().getString("announce-sale.bossbar-settings.style").toUpperCase();
            try {
            	BarStyle style = BarStyle.valueOf(barStyle);
            	if(style == null) {
                	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
                	barStyle = "SOLID";
            	}
            } catch (IllegalArgumentException e) {
            	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
            	barStyle = "SOLID";
            }
            claimSettingsInstance.addSetting("announce-sale.bossbar-settings.color", barColor);
            claimSettingsInstance.addSetting("announce-sale.bossbar-settings.style", barStyle);
            claimSettingsInstance.addSetting("announce-sale.chat", getConfig().getString("announce-sale.chat"));
            claimSettingsInstance.addSetting("announce-sale.title", getConfig().getString("announce-sale.title"));
            claimSettingsInstance.addSetting("announce-sale.actionbar", getConfig().getString("announce-sale.actionbar"));
            
            // Add bossbar settings
            configC = getConfig().getString("bossbar");
            claimSettingsInstance.addSetting("bossbar", configC);
            // Load bossbar settings
            barColor = getConfig().getString("bossbar-settings.color").toUpperCase();
            try {
            	BarColor color = BarColor.valueOf(barColor);
            	if(color == null) {
                    info(ChatColor.RED + "Invalid bossbar color, using default color YELLOW.");
                    barColor = "YELLOW";
            	}
            } catch (IllegalArgumentException e) {
                info(ChatColor.RED + "Invalid bossbar color, using default color YELLOW.");
                barColor = "YELLOW";
            }
            barStyle = getConfig().getString("bossbar-settings.style").toUpperCase();
            try {
            	BarStyle style = BarStyle.valueOf(barStyle);
            	if(style == null) {
                    info(ChatColor.RED + "Invalid bossbar color, using default color YELLOW.");
                    barColor = "YELLOW";
            	}
            } catch (IllegalArgumentException e) {
            	info(ChatColor.RED + "Invalid bossbar style, using default style SOLID.");
            	barStyle = "SOLID";
            }
            claimSettingsInstance.addSetting("bossbar-color", barColor);
            claimSettingsInstance.addSetting("bossbar-style", barStyle);
            
            // Add teleportation delay moving setting
            claimSettingsInstance.addSetting("teleportation-delay-moving", getConfig().getString("teleportation-delay-moving"));
            
            // Expulsion location
            if(getConfig().contains("expulsion-location")) {
            	if (getConfig().getConfigurationSection("expulsion-location").getKeys(false).isEmpty()) {
            		info(ChatColor.RED + "'expulsion-location' : don't forget to set it with /scs setexpulsionlocation.");
            	} else {
	            	World world = Bukkit.getWorld(getConfig().getString("expulsion-location.world"));
	                if (world == null) {
	                	info(ChatColor.RED + "'expulsion-location' : the world is incorrect.");
	                    status[0] = false;
	                    return;
	                }
	                double x = getConfig().getDouble("expulsion-location.x");
	                double y = getConfig().getDouble("expulsion-location.y");
	                double z = getConfig().getDouble("expulsion-location.z");
	                float yaw = (float) getConfig().getDouble("expulsion-location.yaw");
	                float pitch = (float) getConfig().getDouble("expulsion-location.pitch");
	                Location location = new Location(world, x, y, z, yaw, pitch);
	                claimSettingsInstance.setExpulsionLocation(location);
            	}
            }
            
            // Add group settings
            ConfigurationSection groupsSection = getConfig().getConfigurationSection("groups");
            LinkedHashMap<String, String> groups = new LinkedHashMap<>();
            Map<String, Map<String, Double>> groupsSettings = new HashMap<>();
            for (String key : groupsSection.getKeys(false)) {
                if (!key.equalsIgnoreCase("default")) groups.put(key, getConfig().getString("groups." + key + ".permission"));
                Map<String, Double> settings = new HashMap<>();
                settings.put("max-claims", getConfig().getDouble("groups." + key + ".max-claims"));
                settings.put("max-radius-claims", getConfig().getDouble("groups." + key + ".max-radius-claims"));
                settings.put("teleportation-delay", getConfig().getDouble("groups." + key + ".teleportation-delay"));
                settings.put("max-members", getConfig().getDouble("groups." + key + ".max-members"));
                settings.put("claim-cost", getConfig().getDouble("groups." + key + ".claim-cost"));
                settings.put("claim-cost-multiplier", getConfig().getDouble("groups." + key + ".claim-cost-multiplier"));
                settings.put("max-chunks-per-claim", getConfig().getDouble("groups." + key + ".max-chunks-per-claim"));
                settings.put("claim-distance", getConfig().getDouble("groups." + key + ".claim-distance"));
                settings.put("max-chunks-total", getConfig().getDouble("groups." + key + ".max-chunks-total"));
                settings.put("chunk-cost", getConfig().getDouble("groups." + key + ".chunk-cost"));
                settings.put("chunk-cost-multiplier", getConfig().getDouble("groups." + key + ".chunk-cost-multiplier"));
                groupsSettings.put(key, settings);
            }
            claimSettingsInstance.setGroups(groups);
            claimSettingsInstance.setGroupsSettings(groupsSettings);
            
            // Add player settings
            ConfigurationSection playersSection = getConfig().getConfigurationSection("players");
            Map<UUID, Map<String, Double>> playersSettings = new HashMap<>();
            for (String key : playersSection.getKeys(false)) {
                Map<String, Double> settings = new HashMap<>();
                if (getConfig().isSet("players." + key + ".max-claims")) settings.put("max-claims", getConfig().getDouble("players." + key + ".max-claims"));
                if (getConfig().isSet("players." + key + ".max-radius-claims")) settings.put("max-radius-claims", getConfig().getDouble("players." + key + ".max-radius-claims"));
                if (getConfig().isSet("players." + key + ".teleportation-delay")) settings.put("teleportation-delay", getConfig().getDouble("players." + key + ".teleportation-delay"));
                if (getConfig().isSet("players." + key + ".claim-cost")) settings.put("claim-cost", getConfig().getDouble("players." + key + ".claim-cost"));
                if (getConfig().isSet("players." + key + ".claim-cost-multiplier")) settings.put("claim-cost-multiplier", getConfig().getDouble("players." + key + ".claim-cost-multiplier"));
                if (getConfig().isSet("players." + key + ".max-chunks-per-claim")) settings.put("max-chunks-per-claim", getConfig().getDouble("players." + key + ".max-chunks-per-claim"));
                if (getConfig().isSet("players." + key + ".claim-distance")) settings.put("claim-distance", getConfig().getDouble("players." + key + ".claim-distance"));
                if (getConfig().isSet("players." + key + ".max-chunks-total")) settings.put("max-chunks-total", getConfig().getDouble("players." + key + ".max-chunks-total"));
                if (getConfig().isSet("players." + key + ".chunk-cost")) settings.put("chunk-cost", getConfig().getDouble("players." + key + ".chunk-cost"));
                if (getConfig().isSet("players." + key + ".chunk-cost-multiplier")) settings.put("chunk-cost-multiplier", getConfig().getDouble("players." + key + ".chunk-cost-multiplier"));
                if (!settings.isEmpty() && cPlayerMainInstance != null) {
                	UUID uuid = cPlayerMainInstance.getPlayerUUID(key);
                	if(uuid != null) {
                		playersSettings.put(uuid, settings);
                	}
                }
            }
            cPlayerMainInstance.setPlayersConfigSettings(playersSettings);
            
            // Add enabled/disabled settings
            v = new LinkedHashMap<>();
            statusSettings = getConfig().getConfigurationSection("status-settings");
            for (String key : statusSettings.getKeys(false)) {
                v.put(key, statusSettings.getBoolean(key));
            }
            claimSettingsInstance.setEnabledSettings(v);
            
            // Add enabled/disabled settings
            v = new LinkedHashMap<>();
            statusSettings = getConfig().getConfigurationSection("permissions-on-SurvivalRequiringClaims");
            for (String key : statusSettings.getKeys(false)) {
                v.put(key, statusSettings.getBoolean(key));
            }
            claimSettingsInstance.setSurvivalRequiringClaimsSettings(v);
            
            // Add blocked items
            claimSettingsInstance.setRestrictedItems(getConfig().getStringList("blocked-items"));
            
            // Add blocked containers
            claimSettingsInstance.setRestrictedContainers(getConfig().getStringList("blocked-interact-blocks"));
            
            // Add blocked entities
            claimSettingsInstance.setRestrictedEntityType(getConfig().getStringList("blocked-entities"));
            
            // Containers and entities decided by what they are too, not only by the lists above
            claimSettingsInstance.setProtectAllContainers(getConfig().getBoolean("protect-all-containers", true));
            claimSettingsInstance.setProtectEntitiesByCategory(getConfig().getBoolean("protect-entities-by-category", true));
            claimSettingsInstance.setIgnoredEntityTypes(getConfig().getStringList("ignored-entities"));
            
            // Add special blocks
            claimSettingsInstance.setSpecialBlocks(getConfig().getStringList("special-blocks"));
            
            // Add ignored break blocks
            claimSettingsInstance.setBreakBlocksIgnore(getConfig().getStringList("ignored-break-blocks"));
            
            // Add ignored place blocks
            claimSettingsInstance.setPlaceBlocksIgnore(getConfig().getStringList("ignored-place-blocks"));

            // Save config
            saveConfig();
            reloadConfig();
            
            // Load bossbar default settings
            claimBossBarInstance.loadBossbarSettings();
            
            // Add players setting and active their bossbar (/reload prevention)
            if(isFolia) {
                Bukkit.getOnlinePlayers().forEach(p -> {
                	cPlayerMainInstance.addPlayerPermSetting(p);
                	// On the player's own thread: their chunk is theirs to read there, wherever they went meanwhile.
                	p.getScheduler().run(this, task -> {
                		claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
                	}, null);
                });
            } else {
                Bukkit.getOnlinePlayers().forEach(p -> {
                	cPlayerMainInstance.addPlayerPermSetting(p);
                	claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
                });
            }

            info("==========================================================================");
            
            if(status[0]) {
            	sender.sendMessage(getLanguage().getMessage("config-reload-complete"));
            } else {
            	sender.sendMessage(getLanguage().getMessage("config-reload-not-complete"));
            }
    	});
        
        return status[0];
    }
    
    public HikariDataSource getDataSource() { return dataSource; }

    public void info(String msg) {
    	logger.sendMessage(msg);
    }

    public boolean isFolia() { return isFolia; }

    public boolean isPaper() { return isPaper; }

    public String getMinecraftVersion() { return minecraftVersion; }

    public String getUpdateMessage() { return updateMessage; }

    public boolean isUpdateAvailable() { return isUpdateAvailable; }
    
    /**
     * Executes a task asynchronously.
     * 
     * @param gTask The task to execute
     */
    public void executeAsync(Runnable gTask) {
        if (isFolia) {
            Bukkit.getAsyncScheduler().runNow(this, task -> gTask.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(this, gTask);
        }
    }
    
    /**
     * Executes a task asynchronously at a location (for Folia only).
     * 
     * @param gTask The task.
     * @param location The location
     */
    public void executeAsyncLocation(Runnable gTask, Location location) {
    	if (isFolia) {
    		Bukkit.getRegionScheduler().run(instance, location, task -> gTask.run());
    	} else {
    		Bukkit.getScheduler().runTask(instance, gTask);
    	}
    }
    
    /**
     * Executes a task asynchronously.
     * 
     * @param gTask The task to execute
     * @param delay The delay.
     */
    public void executeAsyncLater(Runnable gTask, long delayMillis) {
        if (isFolia) {
            Bukkit.getAsyncScheduler().runDelayed(this, task -> gTask.run(), delayMillis, TimeUnit.MILLISECONDS);
        } else {
        	long delayTicks = Math.max(1, (delayMillis * 20) / 1000);
            Bukkit.getScheduler().runTaskLaterAsynchronously(this, gTask, delayTicks);
        }
    }
    
    /**
     * Executes a task synchronously later.
     * 
     * @param gTask The task to execute
     * @param delayMillis The delay.
     */
    public void executeSyncLater(Runnable gTask, long delayMillis) {
    	long delayTicks = Math.max(1, (delayMillis * 20) / 1000);
        if (isFolia) {
            Bukkit.getGlobalRegionScheduler().runDelayed(this, task -> gTask.run(), delayTicks);
        } else {
            Bukkit.getScheduler().runTaskLater(this, gTask, delayTicks);
        }
    }
    
    /**
     * Executes a task synchronously.
     * 
     * @param gTask The task to execute
     */
    public void executeSync(Runnable gTask) {
        if (isFolia) {
            Bukkit.getGlobalRegionScheduler().execute(this, () -> gTask.run());
        } else {
            Bukkit.getScheduler().runTask(this, gTask);
        }
    }
    
    /**
     * Executes a task synchronously (for entities).
     * 
     * @param player The target player for who execute the task
     * @param gTask The task to execute
     */
    public void executeEntitySync(Player player, Runnable gTask) {
        if (isFolia) {
        	player.getScheduler().execute(this, gTask, null, 0);
        } else {
            Bukkit.getScheduler().runTask(this, gTask);
        }
    }

    /**
     * Executes a task on the player's own thread (their region on Folia, the main thread elsewhere). When Folia
     * drops it because the player left first, {@code retired} runs instead, so that whatever was reserved for the
     * task (chunks being claimed, a claim being bought) is released.
     *
     * @param player The target player for who execute the task
     * @param gTask The task to execute
     * @param retired What to do when the task will never run (may be null)
     */
    public void executeEntitySync(Player player, Runnable gTask, Runnable retired) {
        if (isFolia) {
        	// false: the player is already gone, and Folia runs neither of the two.
        	if (!player.getScheduler().execute(this, gTask, retired, 1) && retired != null) {
        		retired.run();
        	}
        } else {
            Bukkit.getScheduler().runTask(this, gTask);
        }
    }
    
    /**
     * Checks if the server is using Folia.
     */
    public void checkFolia() {
        if (Bukkit.getVersion().toLowerCase().contains("folia")) {
            try {
                Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
                isFolia = true;
            } catch (ClassNotFoundException e) {
                isFolia = false;
            }
            return;
        }
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            isFolia = true;
        } catch (ClassNotFoundException e) {
            isFolia = false;
        }
    }
    
    /**
     * Checks if the server is using Paper/Purpur or a fork of Paper
     */
    public void checkPaper() {
    	if(Bukkit.getVersion().toLowerCase().contains("paper")) {
            try {
                Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask");
                isPaper = true;
            } catch (ClassNotFoundException e) {
            	isPaper = false;
            }
            return;
    	}
        try {
            Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask");
            isPaper = true;
        } catch (ClassNotFoundException e) {
        	isPaper = false;
        }
    }
    
    /**
     * Reloads the language file.
     * 
     * @param plugin The plugin instance
     * @param sender The command sender
     * @param lang The language file to reload
     */
    public void reloadLang(CommandSender sender, String l) {
		String lang = l;
        
        // Check default language file for additions
        File custom = new File(getDataFolder() + File.separator + "langs", lang);
        final boolean check = !custom.exists() ? true : false;
        if (!custom.exists()) {
            lang = "en_US.yml";
        } else {
            updateLangFileWithMissingKeys(lang);
        }
        claimSettingsInstance.addSetting("lang", lang);
        
        // Load selected language file
        File lang_final = new File(getDataFolder() + File.separator + "langs", lang);
        FileConfiguration config = YamlConfiguration.loadConfiguration(lang_final);
        Map<String, String> messages = new HashMap<>();
        for (String key : config.getKeys(false)) {
            String value = config.getString(key);
            messages.put(key, value);
        }
        claimLanguageInstance.setLanguage(messages);
        
        getConfig().set("lang", lang);
        saveConfig();
        reloadConfig();
        
    	if(check) sender.sendMessage("The file you indicate doesn't exists. Using default file.");
    	sender.sendMessage("Language file loaded §7("+l+"§7)§f.");
    	
        if(isFolia) {
            Bukkit.getOnlinePlayers().forEach(p -> {
            	Bukkit.getRegionScheduler().run(this, p.getLocation(), task -> {
            		claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
            	});
            });
        } else {
            Bukkit.getOnlinePlayers().forEach(p -> {
            	claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk());
            });
        }
    }
    
    /**
     * Updates the language file with missing keys and removes obsolete keys.
     * 
     * @param plugin The plugin instance
     * @param file The language file to update
     */
    private void updateLangFileWithMissingKeys(String file) {
        try {
            InputStream defLangStream = getClass().getClassLoader().getResourceAsStream("langs/en_US.yml");
            if (defLangStream == null) return;
            FileConfiguration defConfig = YamlConfiguration.loadConfiguration(new InputStreamReader(defLangStream, StandardCharsets.UTF_8));
            File langFile = new File(getDataFolder() + File.separator + "langs", file);
            if (!langFile.exists()) return;
            FileConfiguration customConfig = YamlConfiguration.loadConfiguration(langFile);
            boolean needSave = false;

            // Add missing keys
            for (String key : defConfig.getKeys(true)) {
                if (!customConfig.contains(key)) {
                    customConfig.set(key, defConfig.get(key));
                    needSave = true;
                }
            }

            // Remove obsolete keys
            Set<String> customConfigKeys = new HashSet<>(customConfig.getKeys(true));
            for (String key : customConfigKeys) {
                if (!defConfig.contains(key) && !key.startsWith("custom-")) {
                    customConfig.set(key, null);
                    needSave = true;
                }
            }

            if (needSave) customConfig.save(langFile);
        } catch (Exception e) {
            getLogger().severe("Failed to update language file with missing keys: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Updates the configuration file with default values, adding missing keys and removing obsolete ones.
     *
     * @param plugin The plugin instance
     */
    public void updateConfigWithDefaults() {
        File configFile = new File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            saveDefaultConfig();
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(configFile);
        InputStream defConfigStream = getResource("config.yml");
        if (defConfigStream == null) return;
        YamlConfiguration defConfig = YamlConfiguration.loadConfiguration(new InputStreamReader(defConfigStream));

        boolean changed = false;

        // Add missing keys
        for (String key : defConfig.getKeys(true)) {
            if (!config.contains(key)) {
                config.set(key, defConfig.get(key));
                changed = true;
            }
        }

        // Remove obsolete keys
        Set<String> configKeys = new HashSet<>(config.getKeys(true));
        for (String key : configKeys) {
            if (!defConfig.contains(key) && !checkKey(key)) {
                config.set(key, null);
                changed = true;
            }
        }
        
        ConfigurationSection defaultGroup = defConfig.getConfigurationSection("groups.default");
        ConfigurationSection groups = defConfig.getConfigurationSection("groups");
        if(addMissingKeysFromDefault(defaultGroup, groups)) changed = true;

        if (changed) {
            try {
                config.save(configFile);
                reloadConfig();
            } catch (java.io.IOException e) {
                getLogger().severe("Failed to save updated config.yml: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }
    
    /**
     * Adds missing keys from the default group to all other groups.
     *
     * @param defaultGroup the ConfigurationSection of the default group
     * @param groups       the ConfigurationSection containing all groups
     */
    private boolean addMissingKeysFromDefault(ConfigurationSection defaultGroup, ConfigurationSection groups) {
    	boolean changed = false;
        for (String groupName : groups.getKeys(false)) {
            if (!groupName.equals("default")) {
                ConfigurationSection group = groups.getConfigurationSection(groupName);
                if (group != null) {
                    changed = addMissingKeys(defaultGroup, group);
                }
            }
        }
        return changed;
    }

    /**
     * Adds missing keys from the default group to the specified group.
     *
     * @param defaultGroup the ConfigurationSection of the default group
     * @param group        the ConfigurationSection of the group to update
     */
    private boolean addMissingKeys(ConfigurationSection defaultGroup, ConfigurationSection group) {
    	boolean changed = false;
        for (String key : defaultGroup.getKeys(false)) {
            if (!group.contains(key)) {
                Object value = defaultGroup.get(key);
                group.set(key, value);
                changed = true;
            }
        }
        return changed;
    }
    
    /**
     * Check the key
     * 
     * @param key The target key
     * @return True if the key must be deleted
     */
    private boolean checkKey(String key) {
    	return key.startsWith("groups.") || key.startsWith("players.") || key.startsWith("expulsion-location") ||
    			key.startsWith("claims-worlds-mode") || key.equals("worlds-disabled") || key.startsWith("world-aliases");
    }
    
    /**
     * Checks for updates for the plugin.
     * 
     * @return The update message.
     */
    public String checkForUpdates() {
        HttpURLConnection connection = null;
        try {
        	URI uri = URI.create("https://raw.githubusercontent.com/Xyness/SimpleClaimSystem/main/version.yml");
            URL url = uri.toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String response = reader.readLine();
                if (!Version.equalsIgnoreCase(response)) {
                    updateMessage = "§4[SCS] §cUpdate available : §l" + response + " §7(You have "+Version+")";
                    isUpdateAvailable = true;
                    return "§cUpdate available : §4"+response;
                } else {
                    isUpdateAvailable = false;
                    return "You are using the latest version";
                }
            }
        } catch (Exception e) {
            return "Error when checking new update";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
    
    /**
     * Checks for updates for the plugin, asynchronously.
     * 
     * @return The update message.
     */
    public CompletableFuture<String> checkForUpdatesAsync() {
        return CompletableFuture.supplyAsync(() -> {
            HttpURLConnection connection = null;
            try {
                URI uri = URI.create("https://raw.githubusercontent.com/Xyness/SimpleClaimSystem/main/version.yml");
                URL url = uri.toURL();
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                    String response = reader.readLine();
                    if (!Version.equalsIgnoreCase(response)) {
                        updateMessage = "§4[SCS] §cUpdate available : §l" + response + " §7(You have "+Version+")";
                        isUpdateAvailable = true;
                        return "§cUpdate available : §4" + response;
                    } else {
                        isUpdateAvailable = false;
                        return "You are using the latest version";
                    }
                }
            } catch (Exception e) {
                return "Error when checking new update";
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }
    
    /**
     * Checks and saves a resource file if it does not exist.
     * 
     * @param plugin The plugin instance
     * @param resource The resource file to check and save
     */
    private void checkAndSaveResource(String resource) {
        File file = new File(getDataFolder() + File.separator + resource);
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            saveResource(resource, false);
        }
    }
    
    public SimpleClaimSystem getInstance() {
        return instance;
    }

    public ClaimMain getMain() {
        return claimInstance;
    }

    public ClaimGuis getGuis() {
        return claimGuisInstance;
    }

    public ClaimSettings getSettings() {
        return claimSettingsInstance;
    }

    public ClaimLanguage getLanguage() {
        return claimLanguageInstance;
    }

    public ClaimWorldGuard getWorldGuard() {
        return claimWorldguardInstance;
    }

    public ClaimVault getVault() {
        return claimVaultInstance;
    }

    public CPlayerMain getPlayerMain() {
        return cPlayerMainInstance;
    }

    public ClaimBossBar getBossBars() {
        return claimBossBarInstance;
    }

    public ClaimDynmap getDynmap() {
        return dynmapInstance;
    }

    public ClaimBluemap getBluemap() {
        return bluemapInstance;
    }

    public ClaimPl3xMap getPl3xMap() {
        return pl3xmapInstance;
    }

    public ClaimPurge getAutopurge() {
        return claimPurgeInstance;
    }
    
    /**
     * Gets the offline player asynchronously.
     * 
     * @param playerName The player's name.
     * @param callback The callback.
     */
    public void getOfflinePlayer(String playerName, Consumer<OfflinePlayer> callback) {
    	CompletableFuture.runAsync(() -> {
    		
    		OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerName);
    		executeSync(() -> {
    			callback.accept(offlinePlayer);
    		});
    		
    	});
    }
    
    /**
     * Define the expulsion location.
     * 
     * @param loc The new expulsion location
     */
    public void setExpulsionLocation(Location loc) {
    	getSettings().setExpulsionLocation(loc);
    	CompletableFuture.runAsync(() -> {
        	FileConfiguration config = getConfig();
        	config.set("expulsion-location.world", loc.getWorld().getName());
        	config.set("expulsion-location.x", loc.getX());
        	config.set("expulsion-location.y", loc.getY());
        	config.set("expulsion-location.z", loc.getZ());
        	config.set("expulsion-location.yaw", loc.getYaw());
        	config.set("expulsion-location.pitch", loc.getPitch());
            saveConfig();
            reloadConfig();
    	});
    }
    
    /**
     * Gets the main Minecraft version (e.g., "1.21" for "1.21.4").
     *
     * @return The main version as a string (e.g., "1.21").
     */
    public void checkMinecraftVersion() {
    	String version = Bukkit.getBukkitVersion();
        String[] parts = version.split("\\.");
        if (parts.length >= 2) {
        	this.minecraftVersion = parts[0] + "." + parts[1];
        } else {
        	this.minecraftVersion = version.split("-")[0];
        }
    }
    
    public void loadGuis() {
        File check_gui = new File(getDataFolder() + File.separator + "guis", "chunk_confirmation.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/chunk_confirmation.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "claim_confirmation.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/claim_confirmation.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "unclaim_confirmation.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/unclaim_confirmation.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "settings.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/settings.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "members.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/members.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "bans.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/bans.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "chunks.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/chunks.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "claims.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/claims.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "claims_owner.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/claims_owner.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "list.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/list.yml", false);
        }
        check_gui = new File(getDataFolder() + File.separator + "guis", "main.yml");
        if (!check_gui.exists()) {
            check_gui.getParentFile().mkdirs();
            saveResource("guis/main.yml", false);
        }
        claimGuisInstance.loadGuiSettings();
    }
    
    public void deleteDirectory(File dir) {
        if (dir.exists()) {
            for (File file : dir.listFiles()) {
                if (file.isDirectory()) {
                    deleteDirectory(file);
                } else {
                    file.delete();
                }
            }
            dir.delete();
        }
    }
}
