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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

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
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.dynmap.DynmapAPI;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerSet;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

import de.bluecolored.bluemap.api.BlueMapAPI;

import fr.xyness.SCS.Commands.*;
import fr.xyness.SCS.Config.ClaimGuis;
import fr.xyness.SCS.Config.ClaimLanguage;
import fr.xyness.SCS.Config.ClaimPurge;
import fr.xyness.SCS.Config.ClaimSettings;
import fr.xyness.SCS.Listeners.*;
import fr.xyness.SCS.Support.*;
import fr.xyness.SCS.Types.CPlayer;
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
    
    /** Instance of ClaimVault for Vault integration (replaced by a reload) */
    private volatile ClaimVault claimVaultInstance;
    
    /** Instance of ClaimbStats for bStats integration */
    private ClaimbStats bStatsInstance;
    
    /** Instance of ClaimMain for claim data */
    private ClaimMain claimInstance;
    
    /** Instance of ClaimGuis for claim gui data */
    private ClaimGuis claimGuisInstance;
    
    /** Instance of ClaimSettings for plugin settings (a reload builds new ones and puts them here in one step) */
    private volatile ClaimSettings claimSettingsInstance;
    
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
    private String Version = "1.14.2";
    
    /** Data source for database connections */
    private volatile HikariDataSource dataSource;
    
    /** What identifies the database in use (see {@link #databaseKey()}): a reload opens another one only when it changes */
    private String dataSourceKey;
    
    /** Connection pools a reload replaced, closed once idle (or when the plugin stops) */
    private final Set<HikariDataSource> retiring = ConcurrentHashMap.newKeySet();
    
    /** Threads of the plugin for the database and the menus */
    private static final int WORKERS = 4;
    
    /** The plugin's own threads for the database and the menus, never the JVM's shared pool (see {@link #getExecutor()}) */
    private volatile ThreadPoolExecutor workers;
    
    /** Runs tasks on {@link #workers} */
    private final Executor executor = this::runOnWorkers;
    
    /** Held by a reload while it runs: a second one asked meanwhile starts once it is done */
    private final Object reloadLock = new Object();
    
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
        startWorkers();

        if (loadConfig(false, Bukkit.getConsoleSender())) {
            info(" ");
            info(ChatColor.GREEN + "Successfully enabled!" + ChatColor.GRAY + " | By Xyness");
            info(ChatColor.GRAY + "Docs: " + ChatColor.WHITE + "https://celestis.dev/plugins/simpleclaimsystem/wiki/getting-started");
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
        // The database work already asked for is done first, then the connection pools are closed.
        stopWorkers();
        if (dataSource != null) {
            dataSource.close();
        }
        retiring.forEach(HikariDataSource::close);
        retiring.clear();

        if (claimBossBarInstance != null && claimSettingsInstance != null) {
        	Bukkit.getOnlinePlayers().forEach(p -> claimBossBarInstance.disableBossBar(p));
        }
        info(" ");
        info(ChatColor.GOLD + "  " + ChatColor.BOLD + "SimpleClaimSystem V2" + ChatColor.RESET + ChatColor.YELLOW + " - Premium Edition");
        info(ChatColor.GRAY + "  Unlock advanced features, priority support & more.");
        info(ChatColor.GRAY + "  " + ChatColor.UNDERLINE + "https://builtbybit.com/resources/simpleclaimsystem.92437/");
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
        info(ChatColor.GRAY + "  " + ChatColor.UNDERLINE + "https://builtbybit.com/resources/simpleclaimsystem.92437/");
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
    	if (reload) {
    		executeAsync(() -> reloadPlugin(sender, true));
    		return true;
    	}
    	return startPlugin();
    }
    
    /**
     * Loads or reloads the plugin configuration.
     * 
     * @return True if the configuration was loaded successfully, false otherwise
     */
    public boolean reloadOnlyConfig(CommandSender sender) {
    	executeAsync(() -> reloadPlugin(sender, false));
    	return true;
    }

    /**
     * Starts the plugin, on the server thread: config, database, listeners, commands, claims and players.
     *
     * @return True if the plugin could start, false otherwise.
     */
    private boolean startPlugin() {
        // Save and reload config
        saveDefaultConfig();
        reloadConfig();
        printBanner();

    	claimInstance = new ClaimMain(this);
    	claimGuisInstance = new ClaimGuis(this);
    	claimSettingsInstance = new ClaimSettings();
    	cPlayerMainInstance = new CPlayerMain(this);
    	claimLanguageInstance = new ClaimLanguage(this);
    	claimBossBarInstance = new ClaimBossBar(this);
    	bStatsInstance = new ClaimbStats();
    	bStatsInstance.enableMetrics(this);
        
        // Update config if necessary
        updateConfigWithDefaults();
        // Check Folia
        checkFolia();
        // Check Paper
        checkPaper();
        // Check version of Minecraft
        checkMinecraftVersion();

        // Nothing reads the settings before the plugin has started: they are filled in place.
        ClaimSettings settings = claimSettingsInstance;
        if (!readSettings(settings, true)) return false;

        // Load guis
        loadGuis();

        // Check database
        if (!openDatabaseAtStart(settings)) return false;

        // Auto-purge settings
        configureAutoPurge();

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

        // A copy of the local database once a day at most (it is never needed until it is)
        if (!claimInstance.isClaimsLocked()) executeAsync(() -> claimInstance.dailyBackup());

        // Load BlueMap markers
        if (bluemapInstance != null && claimSettingsInstance.getBooleanSetting("bluemap")) {
            bluemapInstance.load();
        }

        // Load players
        cPlayerMainInstance.loadPlayers();
        
        // Add player settings
        cPlayerMainInstance.setPlayersConfigSettings(readPlayersSettings());
        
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
        return true;
    }

    /**
     * Reloads the plugin while it runs (/scs reload, or /scs config-reload without the claims and players), off the
     * server thread. The listeners stay registered and the claims in place throughout: the new settings, then the
     * claims read again, are built aside and put in place of the current ones in one step each, so the claims stay
     * protected the whole time (the listeners and claims used to be removed first, and nothing was protected until the
     * database had answered). The database connection pool is kept, unless the config names another database: that
     * one is opened, used from the claims' swap on, and the old pool is closed once none of its connections is in use.
     *
     * @param sender who asked for it, told the outcome
     * @param everything whether the claims, players and menus are read again too (/scs reload)
     */
    private void reloadPlugin(CommandSender sender, boolean everything) {
    	synchronized (reloadLock) {
    		reload(sender, everything);
    	}
    }

    /**
     * The body of {@link #reloadPlugin(CommandSender, boolean)}.
     */
    private void reload(CommandSender sender, boolean everything) {
    	sender.sendMessage(getLanguage().getMessage(everything ? "reload-attempt" : "config-reload-attempt"));
    	info("==========================================================================");
    	boolean complete = true;
    	HikariDataSource replacement = null;
    	HikariDataSource retired = null;
    	try {
            // Save and reload config
            saveDefaultConfig();
            reloadConfig();
            if (everything) printBanner();
            
            // Update config if necessary
            updateConfigWithDefaults();
            // Check Folia
            checkFolia();

            // The settings, built aside: the listeners keep reading the current ones meanwhile.
            ClaimSettings settings = new ClaimSettings();
            if (!readSettings(settings, false)) complete = false;

            // Load guis
            if (everything) loadGuis();

            // The database: the same pool, unless the config names another database (opened here, used once the
            // claims are read from it). /scs config-reload never changes it.
            String key = databaseKey();
            String inUse = claimSettingsInstance.getSetting("database");
            if (!key.equals(dataSourceKey)) {
            	if (everything) {
            		info(ChatColor.YELLOW + "The database settings changed: connecting to the new database.");
            		replacement = openDatabase(key.startsWith("mysql|"), false);
            		if (replacement == null) {
            			info(ChatColor.RED + "The new database cannot be used: the claims stay in the current one.");
            			complete = false;
            		}
            	} else {
            		info(ChatColor.YELLOW + "The database settings changed: they are used after /scs reload or a restart.");
            	}
            }
            settings.addSetting("database", replacement != null ? String.valueOf(key.startsWith("mysql|")) : inUse);

            // The new settings in use, in one step.
            claimSettingsInstance = settings;

            // Auto-purge settings
            configureAutoPurge();
            
            // Save config
            saveConfig();
            reloadConfig();
            
            // Load bossbar default settings
            claimBossBarInstance.loadBossbarSettings();

            if (everything) {
            	// The claims, read again and put in place in one step (with the new database if there is one).
            	ClaimMain.Reloaded reloaded = claimInstance.reloadClaims(replacement);
            	if (!reloaded.read()) {
            		complete = false;
            		if (replacement != null) {
            			replacement.close();
            			claimSettingsInstance.addSetting("database", inUse);
            		}
            	} else if (replacement != null) {
            		dataSourceKey = key;
            		retired = reloaded.previous();
            	}

            	// Load players
            	cPlayerMainInstance.loadPlayers();
            }

            // Add player settings
            cPlayerMainInstance.setPlayersConfigSettings(readPlayersSettings());

            // Online players: their claims count (a reload may have read other claims) and their bossbar, on their
            // own thread. What they were doing (auto-claim, menus) stays.
            Bukkit.getOnlinePlayers().forEach(p -> {
            	CPlayer cPlayer = cPlayerMainInstance.getCPlayer(p.getUniqueId());
            	if (cPlayer != null) cPlayer.setClaimsCount(claimInstance.getPlayerClaimsCount(p.getUniqueId()));
            	executeEntitySync(p, () -> claimBossBarInstance.activeBossBar(p, p.getLocation().getChunk()));
            });
    	} catch (Throwable t) {
    		// What was not put in place yet stays as it was: the claims are still protected.
    		complete = false;
    		getLogger().log(Level.SEVERE, "The reload failed: " + t, t);
    		if (replacement != null && replacement != dataSource) replacement.close();
    	}
    	info("==========================================================================");
    	if (everything) {
    		sender.sendMessage(getLanguage().getMessage(complete ? "reload-complete" : "reload-not-complete"));
    	} else {
    		sender.sendMessage(getLanguage().getMessage(complete ? "config-reload-complete" : "config-reload-not-complete"));
    	}
    	if (retired != null) retireDataSource(retired);
    }

    /**
     * Prints the startup banner (with the update check when it is enabled).
     */
    private void printBanner() {
    	// Startup banner
        String title = "  SimpleClaimSystem v" + Version;
        int boxWidth = 41;
        String padding = " ".repeat(Math.max(1, boxWidth - title.length()));
        info(" ");
        info(ChatColor.DARK_AQUA + "  ┌" + "─".repeat(boxWidth) + "┐");
        info(ChatColor.DARK_AQUA + "  │" + ChatColor.AQUA + title + ChatColor.DARK_AQUA + padding + "│");
        info(ChatColor.DARK_AQUA + "  │" + ChatColor.GRAY + "  Server: " + ChatColor.WHITE + Bukkit.getVersion() + ChatColor.DARK_AQUA);
        info(ChatColor.DARK_AQUA + "  └" + "─".repeat(boxWidth) + "┘");
        info(" ");
        // In the background: an unreachable GitHub held the server's start until the system's TCP timeout
        if(getConfig().getBoolean("check-for-updates")) {
        	checkForUpdatesAsync().thenAccept(result -> info(ChatColor.GRAY + "[SimpleClaimSystem] " + result));
        }
    }

    /**
     * Reads the settings of config.yml into a settings object, and the language file (put in use at once). When the
     * plugin starts, the map integrations are set up and PlaceholderAPI's expansion registered; a reload only reads
     * their settings, and says in the console what needs a restart.
     *
     * @param s the settings to fill
     * @param starting whether the plugin is starting
     * @return false if a setting is wrong in a way the plugin cannot start with (the expulsion world)
     */
    private boolean readSettings(ClaimSettings s, boolean starting) {
    	boolean status = true;
    	String configC;

        // Check GriefPrevention
        if (Bukkit.getPluginManager().getPlugin("GriefPrevention") != null) {
            s.addSetting("griefprevention", "true");
        } else {
            s.addSetting("griefprevention", "false");
        }
        
        // Check PlaceholderAPI
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            s.addSetting("placeholderapi", "true");
            if(starting) new ClaimPlaceholdersExpansion(this).register();
        } else {
            s.addSetting("placeholderapi", "false");
        }
        
        // Check WorldGuard
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") != null) {
            s.addSetting("worldguard", "true");
        } else {
            s.addSetting("worldguard", "false");
        }
        
        // Check Vault
        boolean check_vault = false;
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
        	ClaimVault vault = new ClaimVault();
            if (vault.setupEconomy()) {
                s.addSetting("vault", "true");
                check_vault = true;
            } else {
                s.addSetting("vault", "false");
            }
            claimVaultInstance = vault;
        } else {
            s.addSetting("vault", "false");
        }
        
        // Check Floodgate
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        if (floodgate != null) {
            s.addSetting("floodgate", "true");
        } else {
            s.addSetting("floodgate", "false");
        }
        
        // Check Dynmap
        Plugin dynmap = Bukkit.getPluginManager().getPlugin("dynmap");
        if (dynmap != null) {
            s.addSetting("dynmap", "true");
        } else {
            s.addSetting("dynmap", "false");
        }
        
        // Check Bluemap
        Plugin bluemap = Bukkit.getPluginManager().getPlugin("bluemap");
        if (bluemap != null) {
            s.addSetting("bluemap", "true");
        } else {
            s.addSetting("bluemap", "false");
        }
        
        // Check Pl3xmap
        Plugin pl3xmap = Bukkit.getPluginManager().getPlugin("pl3xmap");
        if (pl3xmap != null) {
            s.addSetting("pl3xmap", "true");
        } else {
            s.addSetting("pl3xmap", "false");
        }

        // Check "langs" folder
        File dossier = new File(getDataFolder(), "langs");
        if (!dossier.exists()) {
            dossier.mkdirs();
        }
        
        // Add update settings
        s.addSetting("check-for-updates", getConfig().getString("check-for-updates"));
        s.addSetting("updates-notifications", getConfig().getString("updates-notifications"));
        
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
        s.addSetting("lang", lang);
        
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
        s.setDefaultValues(defaultSettings);
        // Their codes, as new claims are written with them: computed when the claims load, they were missing from
        // settings built anew by a reload that does not read the claims.
        for (String role : List.of("natural", "visitors", "members")) {
        	StringBuilder code = new StringBuilder();
        	LinkedHashMap<String, Boolean> values = defaultSettings.get(role);
        	if (values != null) values.values().forEach(val -> code.append(val ? "1" : "0"));
        	s.setDefaultValuesCode(code.toString(), role);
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
        	s.addAliase(command, "/claim");
        }
        for(String command : aliases_unclaim) {
        	s.addAliase(command, "/unclaim");
        }
        for(String command : aliases_claims) {
        	s.addAliase(command, "/claims");
        }
        
        // Worlds aliases
        ConfigurationSection worldsAliasesSection = getConfig().getConfigurationSection("world-aliases");
        LinkedHashMap<String, String> worldsAliases = new LinkedHashMap<>();
        for (String key : worldsAliasesSection.getKeys(false)) {
            worldsAliases.put(key, worldsAliasesSection.getString(key));
        }
        s.setWorldAliases(worldsAliases);
        
        // Add Dynmap settings (the map itself is set up when the plugin starts)
        configC = getConfig().getString("dynmap");
        if(configC.equalsIgnoreCase("true") && s.getBooleanSetting("dynmap")) {
            if (starting) {
                DynmapAPI dynmapAPI = (DynmapAPI) dynmap;
                MarkerAPI markerAPI = dynmapAPI.getMarkerAPI();
                if (markerAPI != null) {
                    MarkerSet markerSet = markerAPI.getMarkerSet("SimpleClaimSystem");
                    if (markerSet == null) {
                        markerSet = markerAPI.createMarkerSet("SimpleClaimSystem", "Claims", null, false);
                    }
                    dynmapInstance = new ClaimDynmap(markerSet, this);
                } else {
                    s.addSetting("dynmap", "false");
                }
            } else if (dynmapInstance == null) {
            	info(ChatColor.YELLOW + "'dynmap': restart the server to show the claims on Dynmap.");
            	s.addSetting("dynmap", "false");
            }
        } else {
        	s.addSetting("dynmap", "false");
        }
        s.addSetting("dynmap-claim-border-color", getConfig().getString("dynmap-settings.claim-border-color"));
        s.addSetting("dynmap-claim-fill-color", getConfig().getString("dynmap-settings.claim-fill-color"));
        s.addSetting("dynmap-claim-opacity", String.valueOf(getConfig().getDouble("dynmap-settings.claim-opacity")));
        s.addSetting("dynmap-claim-hover-text", getConfig().getString("dynmap-settings.claim-hover-text"));

        // Add Bluemap settings (the map itself is set up when the plugin starts, or when BlueMap does after it)
        configC = getConfig().getString("bluemap");
        if(configC.equalsIgnoreCase("true") && s.getBooleanSetting("bluemap")) {
            if (starting) {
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
                	s.addSetting("bluemap", "false");
                }
            } else if (bluemapInstance == null) {
            	info(ChatColor.YELLOW + "'bluemap': BlueMap is not ready, or the server must restart to show the claims on it.");
            	s.addSetting("bluemap", "false");
            }
        } else {
        	s.addSetting("bluemap", "false");
        }
        s.addSetting("bluemap-claim-border-color", getConfig().getString("bluemap-settings.claim-border-color"));
        s.addSetting("bluemap-claim-fill-color", getConfig().getString("bluemap-settings.claim-fill-color"));
        s.addSetting("bluemap-claim-opacity", getConfig().getString("bluemap-settings.claim-opacity"));
        s.addSetting("bluemap-claim-hover-text", getConfig().getString("bluemap-settings.claim-hover-text"));

        // Add Pl3xmap settings (the map itself is set up when the plugin starts)
        configC = getConfig().getString("pl3xmap");
        if(configC.equalsIgnoreCase("true") && s.getBooleanSetting("pl3xmap")) {
            if (starting) {
                try {
                    pl3xmapInstance = new ClaimPl3xMap(this);
                } catch (Throwable t) {
                    s.addSetting("pl3xmap", "false");
                }
            } else if (pl3xmapInstance == null) {
            	info(ChatColor.YELLOW + "'pl3xmap': restart the server to show the claims on Pl3xMap.");
            	s.addSetting("pl3xmap", "false");
            }
        } else {
        	s.addSetting("pl3xmap", "false");
        }
        s.addSetting("pl3xmap-claim-border-color", getConfig().getString("pl3xmap-settings.claim-border-color"));
        s.addSetting("pl3xmap-claim-fill-color", getConfig().getString("pl3xmap-settings.claim-fill-color"));
        s.addSetting("pl3xmap-claim-hover-text", getConfig().getString("pl3xmap-settings.claim-hover-text"));
        s.addSetting("pl3xmap-claim-opacity", getConfig().getString("pl3xmap-settings.claim-opacity", "128"));
        
        // Add the message type for protection
        configC = getConfig().getString("protection-message");
        if (configC.equalsIgnoreCase("action_bar") || 
                configC.equalsIgnoreCase("title") ||
                configC.equalsIgnoreCase("subtitle") ||
                configC.equalsIgnoreCase("chat") ||
                configC.equalsIgnoreCase("bossbar")) {
            s.addSetting("protection-message", configC);
        } else {
            info(ChatColor.RED + "'protection-message' must be 'ACTION_BAR', 'TITLE', 'SUBTITLE', 'CHAT' or 'BOSSBAR'. Using default value.");
            s.addSetting("protection-message", "ACTION_BAR");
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
        s.setWorlds(worlds);
        
        // Check the keep chunks loaded
        s.addSetting("keep-chunks-loaded", getConfig().getString("keep-chunks-loaded"));
        
        // Check the max length of the claim name
        s.addSetting("max-length-claim-name", getConfig().getString("max-length-claim-name"));
        
        // Check the max length of the claim description
        s.addSetting("max-length-claim-description", getConfig().getString("max-length-claim-description"));
        
        // Add invitations system setting
        s.addSetting("claim-invitations-system", getConfig().getString("claim-invitations-system"));
        
        // Add invitation expiration delay setting
        s.addSetting("claim-invitation-expiration-delay", getConfig().getString("claim-invitation-expiration-delay"));
        
        // Add confirmation check setting
        s.addSetting("claim-confirmation", getConfig().getString("claim-confirmation"));
        
        // Add claim particles setting
        s.addSetting("claim-particles", getConfig().getString("claim-particles"));
        
        // Add claim particles not enter setting
        s.addSetting("claim-particles-not-enter", getConfig().getString("claim-particles-not-enter"));
        
        // Add claim fly disabled on damage setting
        s.addSetting("claim-fly-disabled-on-damage", getConfig().getString("claim-fly-disabled-on-damage"));
        
        // Add claim fly message setting
        s.addSetting("claim-fly-message-auto-fly", getConfig().getString("claim-fly-message-auto-fly"));
        
        // Check if enter/leave messages in a claim in the action bar are enabled
        s.addSetting("enter-leave-messages", getConfig().getString("enter-leave-messages"));
        
        // Check if enter/leave messages in a claim in the title/subtitle are enabled
        s.addSetting("enter-leave-title-messages", getConfig().getString("enter-leave-title-messages"));
        
        // Check if enter/leave messages in a claim in the chat are enabled
        s.addSetting("enter-leave-chat-messages", getConfig().getString("enter-leave-chat-messages"));
        
        // Check if claims where Visitors is false are displayed in the /claims GUI
        s.addSetting("claims-visitors-off-visible", getConfig().getString("claims-visitors-off-visible"));
        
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
        s.addSetting("map-type", configC);
        
        // Add economy settings
        if (check_vault) {
            s.addSetting("economy", getConfig().getString("economy"));
            s.addSetting("max-sell-price", getConfig().getString("max-sell-price"));
            s.addSetting("claim-cost", getConfig().getString("claim-cost"));
            s.addSetting("claim-cost-multiplier", getConfig().getString("claim-cost-multiplier"));
            s.addSetting("chunk-cost", getConfig().getString("chunk-cost"));
            s.addSetting("chunk-cost-multiplier", getConfig().getString("chunk-cost-multiplier"));
            s.addSetting("use-formatted-number", getConfig().getString("use-formatted-number"));
        } else {
            s.addSetting("economy", "false");
        }
        
        // Add announce sale settings
        s.addSetting("announce-sale.bossbar", getConfig().getString("announce-sale.bossbar"));
        String barColor = getConfig().getString("announce-sale.bossbar-settings.color").toUpperCase();
        try {
        	BarColor color = BarColor.valueOf(barColor);
        	if(color == null) {
                info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
                barColor = "RED";
        	}
        } catch (IllegalArgumentException e) {
            info(ChatColor.RED + "Invalid bossbar color, using default color RED.");
            barColor = "RED";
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
        s.addSetting("announce-sale.bossbar-settings.color", barColor);
        s.addSetting("announce-sale.bossbar-settings.style", barStyle);
        s.addSetting("announce-sale.chat", getConfig().getString("announce-sale.chat"));
        s.addSetting("announce-sale.title", getConfig().getString("announce-sale.title"));
        s.addSetting("announce-sale.actionbar", getConfig().getString("announce-sale.actionbar"));
        
        // Add bossbar settings
        configC = getConfig().getString("bossbar");
        s.addSetting("bossbar", configC);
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
        s.addSetting("bossbar-color", barColor);
        s.addSetting("bossbar-style", barStyle);
        
        // Add teleportation delay moving setting
        s.addSetting("teleportation-delay-moving", getConfig().getString("teleportation-delay-moving"));
        
        // Expulsion location
        if(getConfig().contains("expulsion-location")) {
        	if (getConfig().getConfigurationSection("expulsion-location").getKeys(false).isEmpty()) {
        		info(ChatColor.RED + "'expulsion-location' : don't forget to set it with /scs setexpulsionlocation.");
        	} else {
            	World world = Bukkit.getWorld(getConfig().getString("expulsion-location.world"));
                if (world == null) {
                	info(ChatColor.RED + "'expulsion-location' : the world is incorrect.");
                	if (starting) return false;
                	// A reload carries on with the rest: the players are sent to the main world's spawn meanwhile.
                	status = false;
                } else {
	                double x = getConfig().getDouble("expulsion-location.x");
	                double y = getConfig().getDouble("expulsion-location.y");
	                double z = getConfig().getDouble("expulsion-location.z");
	                float yaw = (float) getConfig().getDouble("expulsion-location.yaw");
	                float pitch = (float) getConfig().getDouble("expulsion-location.pitch");
	                Location location = new Location(world, x, y, z, yaw, pitch);
	                s.setExpulsionLocation(location);
                }
        	}
        }
        
        // Add group settings
        ConfigurationSection groupsSection = getConfig().getConfigurationSection("groups");
        LinkedHashMap<String, String> groups = new LinkedHashMap<>();
        Map<String, Map<String, Double>> groupsSettings = new HashMap<>();
        for (String key : groupsSection.getKeys(false)) {
            if (!key.equalsIgnoreCase("default")) groups.put(key, getConfig().getString("groups." + key + ".permission"));
            Map<String, Double> settings = new HashMap<>();
            settings.put("max-claims", groupSetting(key, "max-claims"));
            settings.put("max-radius-claims", groupSetting(key, "max-radius-claims"));
            settings.put("teleportation-delay", groupSetting(key, "teleportation-delay"));
            settings.put("max-members", groupSetting(key, "max-members"));
            settings.put("claim-cost", groupSetting(key, "claim-cost"));
            settings.put("claim-cost-multiplier", groupSetting(key, "claim-cost-multiplier"));
            settings.put("max-chunks-per-claim", groupSetting(key, "max-chunks-per-claim"));
            settings.put("claim-distance", groupSetting(key, "claim-distance"));
            settings.put("max-chunks-total", groupSetting(key, "max-chunks-total"));
            settings.put("chunk-cost", groupSetting(key, "chunk-cost"));
            settings.put("chunk-cost-multiplier", groupSetting(key, "chunk-cost-multiplier"));
            groupsSettings.put(key, settings);
        }
        s.setGroups(groups);
        s.setGroupsSettings(groupsSettings);
        
        // Add enabled/disabled settings
        v = new LinkedHashMap<>();
        statusSettings = getConfig().getConfigurationSection("status-settings");
        for (String key : statusSettings.getKeys(false)) {
            v.put(key, statusSettings.getBoolean(key));
        }
        s.setEnabledSettings(v);
        
        // Add enabled/disabled settings
        v = new LinkedHashMap<>();
        statusSettings = getConfig().getConfigurationSection("permissions-on-SurvivalRequiringClaims");
        for (String key : statusSettings.getKeys(false)) {
            v.put(key, statusSettings.getBoolean(key));
        }
        s.setSurvivalRequiringClaimsSettings(v);
        
        // Add blocked items
        s.setRestrictedItems(getConfig().getStringList("blocked-items"));
        
        // Add blocked containers
        s.setRestrictedContainers(getConfig().getStringList("blocked-interact-blocks"));
        
        // Add blocked entities
        s.setRestrictedEntityType(getConfig().getStringList("blocked-entities"));
        
        // Containers and entities decided by what they are too, not only by the lists above
        s.setProtectAllContainers(getConfig().getBoolean("protect-all-containers", true));
        s.setProtectEntitiesByCategory(getConfig().getBoolean("protect-entities-by-category", true));
        s.setIgnoredEntityTypes(getConfig().getStringList("ignored-entities"));
        
        // Add special blocks
        s.setSpecialBlocks(getConfig().getStringList("special-blocks"));
        
        // Add ignored break blocks
        s.setBreakBlocksIgnore(getConfig().getStringList("ignored-break-blocks"));
        
        // Add ignored place blocks
        s.setPlaceBlocksIgnore(getConfig().getStringList("ignored-place-blocks"));
        return status;
    }

    /**
     * Reads one of a group's settings. A group that leaves it out takes the default group's:
     * read as 0, it would win over the other groups and mean unlimited, free, no delay or no distance.
     *
     * @param group the group
     * @param setting the setting's key
     * @return the setting's value
     */
    private double groupSetting(String group, String setting) {
        return getConfig().getDouble("groups." + group + "." + setting, getConfig().getDouble("groups.default." + setting));
    }

    /**
     * The settings of the "players" section of config.yml, by player.
     *
     * @return the settings by player UUID
     */
    private Map<UUID, Map<String, Double>> readPlayersSettings() {
        ConfigurationSection playersSection = getConfig().getConfigurationSection("players");
        Map<UUID, Map<String, Double>> playersSettings = new HashMap<>();
        for (String key : playersSection.getKeys(false)) {
            Map<String, Double> settings = new HashMap<>();
            if (getConfig().isSet("players." + key + ".max-claims")) settings.put("max-claims", getConfig().getDouble("players." + key + ".max-claims"));
            if (getConfig().isSet("players." + key + ".max-radius-claims")) settings.put("max-radius-claims", getConfig().getDouble("players." + key + ".max-radius-claims"));
            if (getConfig().isSet("players." + key + ".teleportation-delay")) settings.put("teleportation-delay", getConfig().getDouble("players." + key + ".teleportation-delay"));
            if (getConfig().isSet("players." + key + ".max-members")) settings.put("max-members", getConfig().getDouble("players." + key + ".max-members"));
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
        return playersSettings;
    }

    /**
     * What identifies the database the config names: a reload compares it with the one in use.
     *
     * @return "sqlite", or "mysql|" and the address and account of the MySQL database
     */
    private String databaseKey() {
    	if (!"true".equalsIgnoreCase(getConfig().getString("database"))) return "sqlite";
    	return "mysql|" + getConfig().getString("database-settings.hostname") + "|" + getConfig().getString("database-settings.port")
    			+ "|" + getConfig().getString("database-settings.database_name") + "|" + getConfig().getString("database-settings.username")
    			+ "|" + getConfig().getString("database-settings.password");
    }

    /**
     * Opens the database when the plugin starts: MySQL when the config asks for it, the local file when it does not
     * or when MySQL cannot be used; old data is converted.
     *
     * @param settings the settings, told which one is used
     * @return false if no database could be opened (the plugin cannot start)
     */
    private boolean openDatabaseAtStart(ClaimSettings settings) {
    	String key = databaseKey();
    	String configC = "false";
    	if (key.startsWith("mysql|")) {
    		dataSource = openDatabase(true, true);
    		if (dataSource != null) {
    			configC = "true";
    			dataSourceKey = key;
    		}
    	}
    	if (dataSource == null) {
    		dataSource = openDatabase(false, true);
    		if (dataSource == null) return false;
    		dataSourceKey = "sqlite";
    	}
    	settings.addSetting("database", configC);
    	if ("true".equals(configC)) startDatabaseLease();
    	return true;
    }

    /** This server, as the shared database knows it: the same from one start to the next (folder and port). */
    private volatile String leaseId;

    /**
     * MySQL is read once at the start and never again: two servers on one database each keep their own claims in
     * memory, and give the same chunk twice. This plugin does not keep servers in sync (SimpleClaimSystem2 does), so
     * each server writes when it last ran in scs_servers (every 30 seconds), and the start says loudly when another
     * server used the database in the last 90 seconds. Nothing is refused.
     */
    private void startDatabaseLease() {
    	leaseId = UUID.nameUUIDFromBytes((Bukkit.getWorldContainer().getAbsolutePath() + ":" + Bukkit.getPort()).getBytes(StandardCharsets.UTF_8)).toString();
    	executeAsync(() -> {
    		try (Connection connection = dataSource.getConnection()) {
    			if (otherServerSeen(connection, leaseId, System.currentTimeMillis())) {
    				getLogger().severe("Another server used this MySQL database in the last 90 seconds. SimpleClaimSystem does not keep servers in sync: each one only knows the claims it read at its start, and two servers can give the same chunk twice. Use one database per server (or SimpleClaimSystem2 for a network).");
    			}
    		} catch (SQLException e) {
    			getLogger().warning("Could not check whether another server uses this MySQL database: " + e.getMessage());
    			return;
    		}
    		renewDatabaseLease();
    	});
    }

    /**
     * Creates scs_servers if needed, then says whether a server other than this one used the database in the last
     * 90 seconds.
     *
     * @param connection the database
     * @param serverId this server
     * @param now the time in milliseconds
     */
    static boolean otherServerSeen(Connection connection, String serverId, long now) throws SQLException {
    	try (Statement stmt = connection.createStatement()) {
    		stmt.executeUpdate("CREATE TABLE IF NOT EXISTS scs_servers (server_id VARCHAR(36) PRIMARY KEY, last_seen BIGINT NOT NULL)");
    	}
    	try (java.sql.PreparedStatement ps = connection.prepareStatement("SELECT COUNT(*) FROM scs_servers WHERE server_id <> ? AND last_seen > ?")) {
    		ps.setString(1, serverId);
    		ps.setLong(2, now - 90_000);
    		try (ResultSet rs = ps.executeQuery()) {
    			return rs.next() && rs.getInt(1) > 0;
    		}
    	}
    }

    /**
     * Writes in scs_servers that this server uses the database at this time.
     *
     * @param connection the database
     * @param serverId this server
     * @param now the time in milliseconds
     */
    static void writeLease(Connection connection, String serverId, long now) throws SQLException {
    	try (java.sql.PreparedStatement update = connection.prepareStatement("UPDATE scs_servers SET last_seen = ? WHERE server_id = ?")) {
    		update.setLong(1, now);
    		update.setString(2, serverId);
    		if (update.executeUpdate() == 0) {
    			try (java.sql.PreparedStatement insert = connection.prepareStatement("INSERT INTO scs_servers (server_id, last_seen) VALUES (?, ?)")) {
    				insert.setString(1, serverId);
    				insert.setLong(2, now);
    				insert.executeUpdate();
    			}
    		}
    	}
    }

    /** Writes that this server is using the MySQL database now, then again in 30 seconds while the plugin runs. */
    private void renewDatabaseLease() {
    	if (!isEnabled() || dataSource == null || !"true".equals(claimSettingsInstance == null ? null : claimSettingsInstance.getSetting("database"))) return;
    	try (Connection connection = dataSource.getConnection()) {
    		writeLease(connection, leaseId, System.currentTimeMillis());
    	} catch (SQLException e) {
    		// Only a warning tool: tried again next time
    	}
    	executeAsyncLater(this::renewDatabaseLease, 30_000);
    }

    /**
     * An index on (owner_uuid, claim_name): every change of a claim finds its row by these two columns, which read
     * the whole table without it. Not unique: a database that already holds two claims of the same name for one owner
     * would refuse it. A failure only costs speed, so it is logged and the plugin goes on.
     *
     * @param connection a connection to the database
     * @param mysql whether it is MySQL (a TEXT column needs a prefix length there)
     * @param logger where to say it when the index cannot be added
     */
    static void ensureClaimsIndex(Connection connection, boolean mysql, java.util.logging.Logger logger) {
    	String name = "idx_scs_claims_owner_name";
    	try {
    		try (ResultSet rs = connection.getMetaData().getIndexInfo(connection.getCatalog(), null, "scs_claims_1", false, true)) {
    			while (rs.next()) {
    				if (name.equalsIgnoreCase(rs.getString("INDEX_NAME"))) return;
    			}
    		}
    		try (Statement stmt = connection.createStatement()) {
    			stmt.executeUpdate(mysql
    					? "CREATE INDEX " + name + " ON scs_claims_1 (owner_uuid, claim_name(64))"
    					: "CREATE INDEX IF NOT EXISTS " + name + " ON scs_claims_1 (owner_uuid, claim_name)");
    		}
    	} catch (SQLException e) {
    		logger.warning("Could not add the index " + name + " to scs_claims_1 (the plugin works without it, slower on big databases): " + e.getMessage());
    	}
    }

    /**
     * Opens a database connection pool and creates the tables it needs.
     *
     * @param distant MySQL (true) or the local SQLite file (false)
     * @param starting whether the plugin is starting: the data of older versions is converted then (and only then)
     * @return the pool, or null if it cannot be used (closed then, with the reason in the console)
     */
    private HikariDataSource openDatabase(boolean distant, boolean starting) {
    	HikariDataSource source = null;
    	if (distant) {
            try {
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
                source = new HikariDataSource(configH);
                try (Connection connection = source.getConnection()) {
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
                    		ensureClaimsIndex(connection, true, getLogger());
                    } catch (SQLException e) {
                        info(ChatColor.RED + (starting ? "Error creating tables, using local db." : "Error creating tables."));
                        source.close();
                        return null;
                    }
                    
                    DatabaseMetaData metaData = connection.getMetaData();
                    try (ResultSet resultSet = metaData.getTables(null, null, "scs_claims", new String[]{"TABLE"})) {
                        if(resultSet.next()) {
                        	if (starting) {
                        		dataSource = source;
                        		claimInstance.convertDistantToNewDistant();
                        	} else {
                        		info(ChatColor.YELLOW + "This database has claims of an old version: they are converted at the next start.");
                        	}
                        }
                    }
                }
                return source;
            } catch (SQLException e) {
                info(ChatColor.RED + (starting ? "Error connecting to database, using local db." : "Error connecting to database: " + e.getMessage()));
                if (source != null) source.close();
                return null;
            } catch (RuntimeException e) {
                if (source != null) source.close();
                // At the start, a pool that cannot start stops the plugin, as it always did.
                if (starting) throw e;
                info(ChatColor.RED + "Error connecting to database: " + e.getMessage());
                return null;
            }
    	}
        try {
            HikariConfig configH = new HikariConfig();
            configH.setJdbcUrl("jdbc:sqlite:" + new File(getDataFolder(), "storage.db").getAbsolutePath());
            configH.addDataSourceProperty("cachePrepStmts", "true");
            configH.addDataSourceProperty("prepStmtCacheSize", "250");
            configH.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            configH.setPoolName("SQLitePool");
            configH.setMaximumPoolSize(10);
            configH.setMinimumIdle(2);
            configH.setIdleTimeout(60000);
            configH.setMaxLifetime(600000);
            source = new HikariDataSource(configH);
            try (Connection connection = source.getConnection()) {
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
            		ensureClaimsIndex(connection, false, getLogger());
                }
            }
        } catch (SQLException e) {
            info(ChatColor.RED + (starting ? "Error creating tables, disabling plugin" : "Error creating tables."));
            if (source != null) source.close();
            return null;
        } catch (RuntimeException e) {
            if (source != null) source.close();
            if (starting) throw e;
            info(ChatColor.RED + "Error opening the local database: " + e.getMessage());
            return null;
        }
        
        // Check new DB
        String databasePath = new File(getDataFolder(), "claims.db").getPath();
        File databaseFile = new File(databasePath);

        if (databaseFile.exists()) {
        	if (starting) {
        		dataSource = source;
        		claimInstance.convertLocalToNewLocal();
        	} else {
        		info(ChatColor.YELLOW + "'claims.db' holds claims of an old version: they are converted at the next start.");
        	}
        }
        return source;
    }

    /**
     * Puts another database connection pool in use (a reload whose config names another database, while no claim
     * changes).
     *
     * @param replacement the pool to use from now on
     * @return the pool used before
     */
    HikariDataSource replaceDataSource(HikariDataSource replacement) {
    	HikariDataSource previous = dataSource;
    	dataSource = replacement;
    	return previous;
    }

    /**
     * Closes a connection pool the plugin no longer uses, once none of its connections is borrowed any more (a task
     * that took one just before the switch finishes with it first), half a minute at most. On this reload's thread.
     *
     * @param old the pool
     */
    private void retireDataSource(HikariDataSource old) {
    	retiring.add(old);
    	try {
    		long deadline = System.currentTimeMillis() + 30_000;
    		Thread.sleep(1000);
    		HikariPoolMXBean pool = old.getHikariPoolMXBean();
    		while (pool != null && pool.getActiveConnections() > 0 && System.currentTimeMillis() < deadline) {
    			Thread.sleep(100);
    		}
    	} catch (InterruptedException e) {
    		Thread.currentThread().interrupt();
    	} finally {
    		retiring.remove(old);
    		old.close();
    		info("The connection pool of the previous database is closed.");
    	}
    }
    
    public HikariDataSource getDataSource() { return dataSource; }

    /**
     * The plugin's own threads, for the database and the menus: a few named daemon threads, stopped with the plugin.
     * The database work used to run on the JVM's shared pool, which other plugins can fill (tab completion froze the
     * server that way, GitHub issue #97). A task sent from one of these threads runs right there, so that a task
     * waiting for another (an API call made from a task) never waits behind itself; so does a task sent once they
     * are stopped. No task of theirs ever waits for the server thread or a region thread: a caller there may wait
     * for them.
     *
     * @return the executor
     */
    public Executor getExecutor() { return executor; }

    /**
     * Runs a task on the plugin's own threads.
     *
     * @param task the task
     * @return its result, once done
     */
    public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
    	return CompletableFuture.supplyAsync(task, executor);
    }

    /** A thread of {@link #workers}. */
    private static final class Worker extends Thread {
    	Worker(Runnable task, String name) {
    		super(task, name);
    		setDaemon(true);
    	}
    }

    /**
     * Starts the plugin's threads.
     */
    private void startWorkers() {
    	AtomicInteger count = new AtomicInteger();
    	ThreadPoolExecutor pool = new ThreadPoolExecutor(WORKERS, WORKERS, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
    			task -> new Worker(task, "SimpleClaimSystem worker #" + count.incrementAndGet()));
    	pool.allowCoreThreadTimeOut(true);
    	workers = pool;
    }

    /**
     * Stops the plugin's threads once the tasks already asked for are done (10 seconds at most).
     */
    private void stopWorkers() {
    	ThreadPoolExecutor pool = workers;
    	if (pool == null) return;
    	pool.shutdown();
    	try {
    		if (!pool.awaitTermination(10, TimeUnit.SECONDS)) {
    			getLogger().warning("Database tasks were still running after 10 seconds: stopped.");
    			pool.shutdownNow();
    		}
    	} catch (InterruptedException e) {
    		pool.shutdownNow();
    		Thread.currentThread().interrupt();
    	}
    }

    /**
     * Runs a task on {@link #workers}: right here when called from one of them, or once they are stopped.
     *
     * @param task the task
     */
    private void runOnWorkers(Runnable task) {
    	ThreadPoolExecutor pool = workers;
    	if (pool == null || Thread.currentThread() instanceof Worker) {
    		task.run();
    		return;
    	}
    	try {
    		pool.execute(task);
    	} catch (RejectedExecutionException e) {
    		task.run();
    	}
    }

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
            // A file that cannot be read is never written over with the default messages
            FileConfiguration customConfig = loadYamlStrict(langFile, null);
            if (customConfig == null) return;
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

        // A config.yml that cannot be read (a tab, a missing quote) loaded as an empty file: every default was then
        // added and saved over the administrator's groups, players and worlds. It is left as it is now, and the
        // plugin runs on the values of the jar until it is fixed.
        FileConfiguration config = loadYamlStrict(configFile, null);
        configUnreadable = config == null;
        if (config == null) {
        	getLogger().severe("config.yml cannot be read: it is left as it is, and the default values are used until it is fixed (then /scs reload).");
        	return;
        }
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
    
    /** Whether config.yml could not be read: nothing writes it then (see {@link #updateConfigWithDefaults()}). */
    private volatile boolean configUnreadable = false;

    /**
     * Saves config.yml, unless it could not be read: the file is the administrator's to fix, the values in use are
     * the jar's defaults.
     */
    @Override
    public void saveConfig() {
    	if (configUnreadable) return;
    	super.saveConfig();
    }

    /**
     * Reads a YAML file strictly: an error in it is an error here, not an empty file. A file that does not exist
     * reads as empty.
     *
     * @param file the file
     * @param sender who to tell when it cannot be read (may be null)
     * @return the file's content, or null if it cannot be read (logged)
     */
    public YamlConfiguration loadYamlStrict(File file, org.bukkit.command.CommandSender sender) {
    	YamlConfiguration yaml = new YamlConfiguration();
    	if (!file.exists()) return yaml;
    	try {
    		yaml.load(file);
    		return yaml;
    	} catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException e) {
    		getLogger().severe(file.getName() + " cannot be read, it is left as it is: " + e.getMessage());
    		if (sender != null) sender.sendMessage(getLanguage().getMessage("config-file-unreadable").replace("%file%", file.getName()));
    		return null;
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
     * Reads the auto-purge settings and (re)starts the purge. 'auto-purge-checking' is how often it runs: a number of
     * minutes (60), as it always was, or a duration like 'auto-purge-time-without-login' (30m, 12h, 1d, 1w). It took
     * minutes only, and "30d" was refused with a message that did not say why (GitHub issue #100). A reload stops the
     * running purge first: it used to start a second one beside it.
     */
    private void configureAutoPurge() {
        String enabled = getConfig().getString("auto-purge");
        claimSettingsInstance.addSetting("auto-purge", enabled);
        if (claimPurgeInstance != null) {
            claimPurgeInstance.stopPurge();
            claimPurgeInstance = null;
        }
        if (!"true".equals(enabled)) return;
        // On by default before 1.13.7: said once at each start, as it deletes claims for good
        info(ChatColor.YELLOW + "Auto-purge is on: the claims of players who have not joined this server for " + getConfig().getString("auto-purge-time-without-login")
        		+ " are deleted (a copy is made first with the local database). Set auto-purge: false in config.yml to keep them.");
        if ("true".equalsIgnoreCase(getConfig().getString("database"))) {
        	info(ChatColor.YELLOW + "With a MySQL database shared by several servers, the last login is this server's own: a player who plays only on another server counts as away here.");
        }
        String checking = getConfig().getString("auto-purge-checking");
        claimSettingsInstance.addSetting("auto-purge-checking", checking);
        int minutes = ClaimPurge.checkIntervalMinutes(checking);
        if (minutes < 1) {
            info(ChatColor.RED + "'auto-purge-checking' must be a number of minutes (60) or a duration (30m, 12h, 1d, 1w). Using 60 minutes.");
            minutes = 60;
        }
        String withoutLogin = getConfig().getString("auto-purge-time-without-login");
        claimSettingsInstance.addSetting("auto-purge-time-without-login", withoutLogin);
        if (ClaimPurge.offlineSeconds(withoutLogin) <= 0) {
            // Read as zero, it would purge the claims of every player who is offline.
            info(ChatColor.RED + "'auto-purge-time-without-login' must be a duration with its unit (14d, 2w, 6M). The auto-purge stays off until it is fixed.");
            return;
        }
        claimPurgeInstance = new ClaimPurge(this);
        claimPurgeInstance.startPurge(minutes, withoutLogin);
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
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String response = reader.readLine();
                if (fr.xyness.SCS.Utils.Versions.isNewer(response, Version)) {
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
        return supplyAsync(() -> {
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
                    if (fr.xyness.SCS.Utils.Versions.isNewer(response, Version)) {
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
    	// On the scheduler's threads, not the JVM's shared pool: a name lookup can wait on the network.
    	executeAsync(() -> {
    		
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
    	executeAsync(() -> {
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
