package fr.xyness.SCS.Config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fish;
import org.bukkit.entity.Golem;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Vehicle;
import org.bukkit.inventory.InventoryHolder;

import fr.xyness.SCS.Compat;
import fr.xyness.SCS.Types.WorldMode;

/**
 * ClaimSettings class handles various settings and configurations for the plugin.
 */
public class ClaimSettings {

    /**
     * Hash sets of the lists below, for the checks made at each interaction (the lists were searched one by one).
     * Replaced as a whole each time their list is set.
     */
    private volatile Set<Material> restrictedItemsLookup = new HashSet<>();
    private volatile Set<Material> restrictedInteractBlocksLookup = new HashSet<>();
    private volatile Set<EntityType> restrictedEntityTypeLookup = new HashSet<>();
    private volatile Set<Material> specialBlocksLookup = new HashSet<>();

    /** List of restricted items. */
    private List<Material> restrictedItems = new ArrayList<>();
    
    /** List of restricted interactable blocks. */
    private List<Material> restrictedInteractBlocks = new ArrayList<>();
    
    /** List of restricted entity types. */
    private List<EntityType> restrictedEntityType = new ArrayList<>();
    
    /** Whether every container counts as a restricted interact block, listed or not (protect-all-containers). */
    private boolean protectAllContainers = true;
    
    /** Materials already found to be containers or not, decided once per material. */
    private final Map<Material, Boolean> containerTypes = new ConcurrentHashMap<>();
    
    /** Whether entities are restricted by their kind too, listed or not (protect-entities-by-category). */
    private boolean protectEntitiesByCategory = true;
    
    /** Entity types the categories never restrict (ignored-entities). */
    private Set<EntityType> ignoredEntityTypes = new HashSet<>();
    
    /** List of special blocks. */
    private List<Material> specialBlocks = new ArrayList<>();
    
    /** List of ignored break blocks. */
    private List<Material> BreakBlocksIgnore = new ArrayList<>();
    
    /** List of ignored place blocks. */
    private List<Material> PlaceBlocksIgnore = new ArrayList<>();
    
    /** Map of aliases, key for aliase, value for real command */
    private Map<String,String> aliases = new ConcurrentHashMap<>();

    /** Default values for settings. */
    private Map<String,LinkedHashMap<String, Boolean>> defaultValues = new ConcurrentHashMap<>();
    
    /** Code for default values for natural. */
    private String defaultValuesCode_Natural;
    
    /** Code for default values for visitors. */
    private String defaultValuesCode_Visitors;
    
    /** Code for default values for members. */
    private String defaultValuesCode_Members;
    
    /** Enabled settings map. */
    private Map<String, Boolean> enabledSettings = new ConcurrentHashMap<>();

    /** SurvivalRequiringClaims settings map. */
    private Map<String, Boolean> SurvivalRequiringClaimsSettings = new ConcurrentHashMap<>();

    /** General settings map. */
    private Map<String, String> settings = new ConcurrentHashMap<>();
    
    /** Groups and their corresponding values. */
    private LinkedHashMap<String, String> groups = new LinkedHashMap<>();
    
    /** Group settings map. */
    private Map<String, Map<String, Double>> groupsSettings = new ConcurrentHashMap<>();

    /** Map of mode of worlds. */
    private Map<String,WorldMode> worlds = new ConcurrentHashMap<>();

    /** Map of worlds aliases. */
    private Map<String,String> worldsAliases = new ConcurrentHashMap<>();
    
    /** Location of the expulsion */
    private Location expulsionLocation;

    /**
     * Clears all settings and configurations.
     */
    public void clearAll() {
        restrictedItems.clear();
        restrictedInteractBlocks.clear();
        restrictedItemsLookup = new HashSet<>();
        restrictedInteractBlocksLookup = new HashSet<>();
        restrictedEntityTypeLookup = new HashSet<>();
        specialBlocksLookup = new HashSet<>();
        containerTypes.clear();
        restrictedEntityType.clear();
        ignoredEntityTypes.clear();
        specialBlocks.clear();
        BreakBlocksIgnore.clear();
        PlaceBlocksIgnore.clear();
        defaultValues.clear();
        enabledSettings.clear();
        settings.clear();
        groups.clear();
        groupsSettings.clear();
        worlds.clear();
        aliases.clear();
        worldsAliases.clear();
    }
    
    /**
     * Gets the world aliase.
     * 
     * @param world The world name.
     * @return The world aliase.
     */
    public String getWorldAliase(String world) {
    	return worldsAliases.getOrDefault(world, world);
    }
    
    /**
     * Sets the worlds aliases.
     * 
     * @param worldsAliases
     */
    public void setWorldAliases(Map<String,String> worldsAliases) {
    	this.worldsAliases = worldsAliases;
    }

    /**
     * Gets the default values code.
     *
     * @param role The role to get default values for
     * @return The default values code.
     */
    public String getDefaultValuesCode(String role) {
        switch(role) {
	        case "natural":
	        	return defaultValuesCode_Natural;
	        case "visitors":
	        	return defaultValuesCode_Visitors;
	        case "members":
	        	return defaultValuesCode_Members;
	        case "all":
	        	return "natural:"+defaultValuesCode_Natural+";visitors:"+defaultValuesCode_Visitors+";members:"+defaultValuesCode_Members;
	    	default:
	    		return "";
        }
    }

    /**
     * Sets the default values code.
     *
     * @param s The default values code to set.
     * @param role The role to set default values for
     */
    public void setDefaultValuesCode(String s, String role) {
        switch(role) {
	        case "natural":
	        	this.defaultValuesCode_Natural = s;
	        case "visitors":
	        	this.defaultValuesCode_Visitors = s;
	        case "members":
	        	this.defaultValuesCode_Members = s;
	    	default:
	    		return;
        }
    }
    
    /**
     * Add a new aliase.
     * 
     * @param key The aliase.
     * @param value The real command.
     */
    public void addAliase(String key, String value) {
    	aliases.put(key.toLowerCase(Locale.ROOT), value);
    }
    
    /**
     * Gets an aliase.
     * 
     * @param key The aliase to check.
     * @return The aliase.
     */
    public String getAliase(String key) {
    	return aliases.get(key.toLowerCase(Locale.ROOT));
    }
    
    /**
     * Gets the aliases of a command.
     * 
     * @param value The real command.
     * @return The aliases.
     */
    public Set<String> getAliasesFromCommand(String value){
    	return aliases.values().stream()
    			.filter(s -> s.equals(value))
    			.collect(Collectors.toSet());
    }

    /**
     * Checks if the material is a restricted container.
     *
     * @param item The material to check.
     * @return true if the material is a restricted container, false otherwise.
     */
    public boolean isRestrictedContainer(Material item) {
        return restrictedInteractBlocksLookup.contains(item);
    }
    
    /**
     * Checks if a block is a restricted container: listed, or a container the list does not name. The list alone
     * missed the copper chests as they weather, the shelves, decorated pots and vaults, and an existing server never
     * gets new entries in its list. A lectern is not one: reading it stays free, taking its book is checked apart.
     *
     * @param block The block to check.
     * @return true if the block is a restricted container, false otherwise.
     */
    public boolean isRestrictedContainer(Block block) {
        Material type = block.getType();
        if (restrictedInteractBlocksLookup.contains(type)) return true;
        if (!protectAllContainers) return false;
        Boolean known = containerTypes.get(type);
        if (known == null) {
        	known = isContainerBlock(block);
        	containerTypes.put(type, known);
        }
        return known;
    }
    
    /** Whether Block#getState(boolean) exists here (Paper): the state without a copy of the block's contents. */
    private static volatile boolean stateWithoutSnapshot = true;
    
    /**
     * Whether a block is a container, decided by what it is rather than by a list.
     */
    private static boolean isContainerBlock(Block block) {
    	String name = block.getType().name();
    	if (name.equals("LECTERN")) return false;
    	if (name.endsWith("COPPER_CHEST") || name.endsWith("_SHELF") || name.equals("DECORATED_POT") || name.equals("VAULT")) return true;
    	try {
    		BlockState state;
    		if (stateWithoutSnapshot) {
    			try {
    				state = block.getState(false);
    			} catch (LinkageError e) {
    				stateWithoutSnapshot = false;
    				state = block.getState();
    			}
    		} else {
    			state = block.getState();
    		}
    		return state instanceof InventoryHolder;
    	} catch (RuntimeException e) {
    		return false;
    	}
    }
    
    /**
     * Whether taking the book of a lectern is checked: with every container, or when the list names the lectern.
     *
     * @return true if it is checked.
     */
    public boolean protectsLecternBooks() {
    	return protectAllContainers || restrictedInteractBlocksLookup.contains(Material.LECTERN);
    }
    
    /**
     * Sets whether every container counts as a restricted interact block (protect-all-containers).
     *
     * @param value the value.
     */
    public void setProtectAllContainers(boolean value) {
    	this.protectAllContainers = value;
    	containerTypes.clear();
    }

    /**
     * Checks if the entity type is restricted.
     *
     * @param e The entity type to check.
     * @return true if the entity type is restricted, false otherwise.
     */
    public boolean isRestrictedEntityType(EntityType e) {
        return restrictedEntityTypeLookup.contains(e);
    }
    
    /**
     * Checks if an entity is restricted: its type is listed, or it is of a kind visitors should not use, whatever its
     * exact type. The list alone missed chest boats, storage minecarts and every boat but the oak one on recent
     * versions. Players never are.
     *
     * @param entity The entity to check.
     * @return true if the entity is restricted, false otherwise.
     */
    public boolean isRestrictedEntity(Entity entity) {
        if (entity instanceof Player) return false;
        EntityType type = entity.getType();
        if (restrictedEntityTypeLookup.contains(type)) return true;
        if (!protectEntitiesByCategory || ignoredEntityTypes.contains(type)) return false;
        // An NPC of another plugin (Citizens marks them) is the server's, not something visitors would take.
        if (entity.hasMetadata("NPC")) return false;
        return entity instanceof Vehicle           // boats and rafts of every wood, minecarts of every kind, mounts
            || entity instanceof InventoryHolder   // chest boats, chest and hopper minecarts, villagers, allays, llamas
            || entity instanceof Tameable          // wolves, cats, parrots, horses
            || entity instanceof Animals           // cows, sheep, goats, axolotls, camels, happy ghasts (lead, shear, milk, bucket)
            || entity instanceof Fish              // fish, taken with a bucket
            || entity instanceof Golem             // iron, snow and copper golems
            || entity instanceof Hanging           // item frames, paintings, leash knots
            || entity instanceof ArmorStand;
    }
    
    /**
     * Sets whether entities are restricted by their kind too (protect-entities-by-category).
     *
     * @param value the value.
     */
    public void setProtectEntitiesByCategory(boolean value) {
    	this.protectEntitiesByCategory = value;
    }
    
    /**
     * Sets the entity types the categories never restrict (ignored-entities).
     *
     * @param names the entity type names.
     */
    public void setIgnoredEntityTypes(List<String> names) {
    	Set<EntityType> types = new HashSet<>();
    	names.forEach(name -> types.addAll(entityTypes(name)));
    	this.ignoredEntityTypes = types;
    }
    
    /**
     * The entity types a configured name stands for: its constant, under the name it has on this version or the one
     * it had before or after the 1.20.5 renames (MINECART_CHEST is CHEST_MINECART), or its key ("minecraft:oak_boat"
     * or "oak_boat"). BOAT and CHEST_BOAT, single types before 1.21.2, stand for the boats and rafts of every wood.
     * Constants are found by name rather than with EntityType.valueOf, which Paper rewrites for a plugin built against
     * an older API (BOAT answered the oak boat alone) and does not rewrite with -Dpaper.disableOldApiSupport.
     */
    private static List<EntityType> entityTypes(String configured) {
    	List<EntityType> types = new ArrayList<>();
    	if (configured == null || configured.isBlank()) return types;
    	String name = configured.trim().toUpperCase(Locale.ROOT);
    	if (name.startsWith("MINECRAFT:")) name = name.substring("MINECRAFT:".length());
    	if ((name.equals("BOAT") || name.equals("CHEST_BOAT")) && Compat.constant(EntityType.class, name) == null) {
    		boolean chest = name.equals("CHEST_BOAT");
    		for (EntityType type : EntityType.values()) {
    			String n = type.name();
    			boolean isChest = n.endsWith("_CHEST_BOAT") || n.endsWith("_CHEST_RAFT");
    			if (isChest == chest && (n.endsWith("_BOAT") || n.endsWith("_RAFT"))) types.add(type);
    		}
    		if (!types.isEmpty()) return types;
    	}
    	EntityType constant = Compat.entityType(name);
    	if (constant != null) {
    		types.add(constant);
    		return types;
    	}
    	try {
    		@SuppressWarnings("deprecation")
    		EntityType byName = EntityType.fromName(name.toLowerCase(Locale.ROOT));
    		if (byName != null) types.add(byName);
    	} catch (RuntimeException | LinkageError ignored) {
    		// fromName is gone from this version
    	}
    	return types;
    }

    /**
     * Checks if the material is a restricted item.
     *
     * @param item The material to check.
     * @return true if the material is a restricted item, false otherwise.
     */
    public boolean isRestrictedItem(Material item) {
        return restrictedItemsLookup.contains(item);
    }
    
    /**
     * Checks if the material is a ignored break block.
     *
     * @param item The material to check.
     * @return true if the material is a ignored break block, false otherwise.
     */
    public boolean isBreakBlockIgnore(Material item) {
        return BreakBlocksIgnore.contains(item);
    }
    
    /**
     * Checks if the material is a ignored place block.
     *
     * @param item The material to check.
     * @return true if the material is a ignored place block, false otherwise.
     */
    public boolean isPlaceBlockIgnore(Material item) {
        return PlaceBlocksIgnore.contains(item);
    }
    
    /**
     * Checks if the material is a special block.
     *
     * @param item The material to check.
     * @return true if the material is a special block, false otherwise.
     */
    public boolean isSpecialBlock(Material item) {
        return specialBlocksLookup.contains(item);
    }

    /**
     * Sets the disabled worlds.
     *
     * @param w The set of worlds to disable.
     */
    public void setWorlds(Map<String,WorldMode> w) {
        worlds = w;
    }
    
    /**
     * Gets a WorldMode.
     * 
     * @param world The world.
     * @return The world mode.
     */
    public WorldMode getWorldMode(String world) {
    	WorldMode mode = worlds.get(world);
    	return mode == null ? WorldMode.SURVIVAL : mode;
    }
    
    /**
     * Set the expulsion location.
     * 
     * @param expulsionLocation The expulsion location.
     */
    public void setExpulsionLocation(Location expulsionLocation) {
    	this.expulsionLocation = expulsionLocation;
    }
    
    /**
     * Gets the expulsion location.
     * 
     * @return The expulsion location.
     */
    public Location getExpulsionLocation() {
    	return expulsionLocation;
    }

    /**
     * Sets the groups from the configuration.
     *
     * @param g The groups to set.
     */
    public void setGroups(LinkedHashMap<String, String> g) {
        groups = g;
    }

    /**
     * Sets the groups' settings from the configuration.
     *
     * @param g The groups' settings to set.
     */
    public void setGroupsSettings(Map<String, Map<String, Double>> g) {
        groupsSettings = g;
    }

    /**
     * Gets the groups' settings.
     *
     * @return The groups' settings.
     */
    public Map<String, Map<String, Double>> getGroupsSettings() {
        return groupsSettings;
    }

    /**
     * Gets the groups.
     *
     * @return The set of groups.
     */
    public Set<String> getGroups() {
        return groupsSettings.keySet();
    }

    /**
     * Gets the groups' values.
     *
     * @return The groups' values.
     */
    public LinkedHashMap<String, String> getGroupsValues() {
        return groups;
    }

    /**
     * Gets the default values for permissions (claim settings).
     *
     * @return The default values map.
     */
    public Map<String,LinkedHashMap<String, Boolean>> getDefaultValues() {
        return defaultValues;
    }

    /**
     * Checks if a setting is enabled.
     *
     * @param p The setting to check.
     * @return true if the setting is enabled, false otherwise.
     */
    public boolean isEnabled(String p) {
        return enabledSettings.get(p);
    }

    /**
     * Adds a new setting.
     *
     * @param s The setting key.
     * @param p The setting value.
     */
    public void addSetting(String s, String p) {
        settings.put(s, p);
    }

    /**
     * Gets a boolean value from the setting name.
     *
     * @param s The setting name.
     * @return The boolean value of the setting.
     */
    public boolean getBooleanSetting(String s) {
    	return Boolean.parseBoolean(settings.get(s));
    }

    /**
     * Gets the value of a setting.
     *
     * @param s The setting name.
     * @return The value of the setting.
     */
    public String getSetting(String s) {
    	return settings.containsKey(s) ? settings.get(s) : "";
    }

    /**
     * Gets the list of restricted items.
     *
     * @return The list of restricted items.
     */
    public List<Material> getRestrictedItems() {
        return restrictedItems;
    }

    /**
     * Gets the list of restricted containers.
     *
     * @return The list of restricted containers.
     */
    public List<Material> getRestrictedContainers() {
        return restrictedInteractBlocks;
    }

    /**
     * Gets the list of restricted entity types.
     *
     * @return The list of restricted entity types.
     */
    public List<EntityType> getRestrictedEntityType() {
        return restrictedEntityType;
    }
    
    /**
     * Gets the list of special blocks.
     *
     * @return The list of special blocks.
     */
    public List<Material> getSpecialBlocks() {
        return specialBlocks;
    }
    
    /**
     * Gets the list of ignored break blocks.
     *
     * @return The list of ignored break blocks.
     */
    public List<Material> getBreakBlocksIgnore() {
        return BreakBlocksIgnore;
    }
    
    /**
     * Gets the list of ignored place blocks.
     *
     * @return The list of ignored place blocks.
     */
    public List<Material> getPlaceBlocksIgnore() {
        return PlaceBlocksIgnore;
    }

    /**
     * Sets the default values.
     *
     * @param v The default values to set.
     */
    public void setDefaultValues(Map<String,LinkedHashMap<String, Boolean>> v) {
        defaultValues = v;
    }

    /**
     * Sets the enabled settings.
     *
     * @param v The enabled settings to set.
     */
    public void setEnabledSettings(Map<String, Boolean> v) {
        enabledSettings = v;
    }
    
    /**
     * Sets the settings for SurvivalRequiringClaims mode.
     * 
     * @param v The settings.
     */
    public void setSurvivalRequiringClaimsSettings(Map<String, Boolean> v) {
    	SurvivalRequiringClaimsSettings = v;
    }
    
    /**
     * Gets a SurvivalRequiringClaims setting.
     * 
     * @param setting The setting to get.
     * @return True if enabled, false otherwise.
     */
    public boolean getSettingSRC(String setting) {
    	return SurvivalRequiringClaimsSettings.get(setting);
    }

    /**
     * Sets the restricted items.
     *
     * @param mat The list of material names to restrict.
     */
    public void setRestrictedItems(List<String> mat) {
        restrictedItems.clear();
        mat.stream()
            .map(Material::matchMaterial)
            .filter(Objects::nonNull)
            .forEach(restrictedItems::add);
        restrictedItemsLookup = new HashSet<>(restrictedItems);
    }

    /**
     * Sets the restricted containers.
     *
     * @param mat The list of material names to restrict as containers.
     */
    public void setRestrictedContainers(List<String> mat) {
        restrictedInteractBlocks.clear();
        mat.stream()
            .map(Material::matchMaterial)
            .filter(Objects::nonNull)
            .forEach(restrictedInteractBlocks::add);
        restrictedInteractBlocksLookup = new HashSet<>(restrictedInteractBlocks);
    }

    /**
     * Sets the restricted entity types.
     *
     * @param mat The list of entity type names to restrict.
     */
    public void setRestrictedEntityType(List<String> mat) {
        restrictedEntityType.clear();
        // By constant first: on recent versions fromName("BOAT") meant the oak boat only, or nothing at all.
        mat.forEach(name -> entityTypes(name).forEach(type -> {
        	if (!restrictedEntityType.contains(type)) restrictedEntityType.add(type);
        }));
        restrictedEntityTypeLookup = new HashSet<>(restrictedEntityType);
    }

    /**
     * Sets the special blocks.
     *
     * @param mat The list of material names to restrict.
     */
    public void setSpecialBlocks(List<String> mat) {
        specialBlocks.clear();
        mat.stream()
            .map(Material::matchMaterial)
            .filter(Objects::nonNull)
            .forEach(specialBlocks::add);
        specialBlocksLookup = new HashSet<>(specialBlocks);
    }

    /**
     * Sets the ignored break blocks.
     *
     * @param mat The list of ignored break blocks.
     */
    public void setBreakBlocksIgnore(List<String> mat) {
        BreakBlocksIgnore.clear();
        mat.stream()
            .map(Material::matchMaterial)
            .filter(Objects::nonNull)
            .forEach(BreakBlocksIgnore::add);
    }

    /**
     * Sets the ignored place blocks.
     *
     * @param mat The list of ignored place blocks.
     */
    public void setPlaceBlocksIgnore(List<String> mat) {
        PlaceBlocksIgnore.clear();
        mat.stream()
            .map(Material::matchMaterial)
            .filter(Objects::nonNull)
            .forEach(PlaceBlocksIgnore::add);
    }

    /**
     * Gets the status of enabled/disabled settings.
     *
     * @return The map of enabled/disabled settings.
     */
    public Map<String, Boolean> getStatusSettings() {
        return enabledSettings;
    }
}
