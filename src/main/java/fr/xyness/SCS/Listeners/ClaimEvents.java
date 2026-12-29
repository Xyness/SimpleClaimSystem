package fr.xyness.SCS.Listeners;

import fr.xyness.SCS.Types.SafeChunk;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.WeatherType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.PistonMoveReaction;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Bed;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.WitherSkull;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.projectiles.BlockProjectileSource;
import org.bukkit.util.Vector;

import fr.xyness.SCS.Compat;
import fr.xyness.SCS.SimpleClaimSystem;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Types.CustomSet;
import fr.xyness.SCS.Types.WorldMode;

/**
 * Event listener for claim-related events.
 */
public class ClaimEvents implements Listener {

    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;
    
    // Potions effect to cancel, found by name: several were renamed in 1.20.5 (HARM is INSTANT_DAMAGE, SLOW is SLOWNESS...),
    // and the old names, read straight from the code, kept this listener from being made (no protection at all) on a
    // server that does not rewrite them.
    private static final List<PotionEffectType> NEGATIVE_EFFECTS = Compat.HARMFUL_EFFECTS;

    /** The faces a redstone signal reaches. */
    private static final BlockFace[] REDSTONE_FACES = { BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST };

    /**
     * Constructor for ClaimEvents.
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public ClaimEvents(SimpleClaimSystem instance) {
    	this.instance = instance;
    }

    /**
     * Handles player command pre process.
     * 
     * @param event The PlayerCommandPreprocessEvent event.
     */
    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        int space = message.indexOf(' ');
        String command = (space < 0 ? message : message.substring(0, space)).toLowerCase(Locale.ROOT);
        String aliase = instance.getSettings().getAliase(command);
        if(aliase != null) {
            // Only the label is swapped: the arguments keep their case (a claim name, a description), and the alias is
            // not read as a regular expression.
            event.setMessage(aliase + (space < 0 ? "" : message.substring(space)));
        }
    }
    
    
	
	/**
	 * Handles player glide event for Elytra.
	 * @param event the EntityToggleGlideEvent.
	 */
    @EventHandler
    public void onPlayerToggleGlide(EntityToggleGlideEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getWorld().getName());
        if (event.getEntity() instanceof Player) {
            if (event.isGliding()) {
            	Player player = (Player) event.getEntity();
            	if (player.hasPermission("scs.bypass")) return;
            	Chunk chunk = player.getLocation().getChunk();
                Claim claim = instance.getMain().getClaim(chunk);
                if (claim != null) {
                    if (!claim.getPermissionForPlayer("Elytra", player)) {
                    	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("elytra"), instance.getSettings().getSetting("protection-message"));
                    	event.setCancelled(true);
                    }
                } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Elytra")) {
                	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("elytra-mode"), instance.getSettings().getSetting("protection-message"));
                	event.setCancelled(true);
                }
            }
        }
    }
    
    /**
     * Handles the projectile launch event.
     * 
     * @param event The ProjectileLaunchEvent event.
     */
    @EventHandler
    public void onFireworkLaunch(ProjectileLaunchEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getWorld().getName());
        if (event.getEntity() instanceof Firework) {
            Firework firework = (Firework) event.getEntity();
            if(firework.getShooter() instanceof Player) {
                Player player = (Player) firework.getShooter();
                if (player == null) return;
                if (player.hasPermission("scs.bypass")) return;
                if (player.isGliding() || player.getTargetBlockExact(5) == null) {
                	Chunk chunk = player.getLocation().getChunk();
                    Claim claim = instance.getMain().getClaim(chunk);
                    if (claim != null) {
                        if (!claim.getPermissionForPlayer("Elytra", player)) {
                        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("elytra"), instance.getSettings().getSetting("protection-message"));
                        	event.setCancelled(true);
                        }
                    } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Elytra")) {
                    	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("elytra-mode"), instance.getSettings().getSetting("protection-message"));
                    	event.setCancelled(true);
                    }
                }
            }
        }
    }
	
	/**
	 * Handles player damage events by splash potion (to prevent pvp)
	 * @param event the potion splash event
	 */
	@EventHandler
	public void onPotionSplash(PotionSplashEvent event) {
		ThrownPotion thrownPotion = event.getPotion();
		if (!(thrownPotion.getShooter() instanceof Player damager)) return;
		if (damager.hasPermission("scs.bypass")) return;
		if (!isHarmful(thrownPotion.getEffects())) return;
		WorldMode mode = instance.getSettings().getWorldMode(thrownPotion.getWorld().getName());

		// Each player hit on their own: the thrower keeps the effects (they used to stop the check for everyone else),
		// a player standing where PvP is off is spared.
		for (LivingEntity entity : event.getAffectedEntities()) {
			if (!(entity instanceof Player player) || player.equals(damager)) continue;
			Claim claim = instance.getMain().getClaim(SafeChunk.of(player.getLocation()));
			if (claim != null) {
				if (!claim.getPermission("Pvp", "Natural")) {
					instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("pvp"), instance.getSettings().getSetting("protection-message"));
					event.setIntensity(player, 0.0);
				}
			} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Pvp")) {
				instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("pvp-mode"), instance.getSettings().getSetting("protection-message"));
				event.setIntensity(player, 0.0);
			}
		}
	}
	
	/**
	 * Whether something shot by a block (a dispenser) may hurt what stands in a claim: yes from inside a claim of the
	 * same owner; otherwise a player only where PvP is on, anything else that is not a monster only where visitors may
	 * do damages. Dispensers two blocks or more outside a claim used to shoot arrows and potions into it freely.
	 *
	 * @param source the block that shot
	 * @param target what is hit
	 * @return true if the hit may happen
	 */
	private boolean blockShotAllowed(BlockProjectileSource source, Entity target) {
		if (target instanceof Monster) return true;
		Claim claim = instance.getMain().getClaim(SafeChunk.of(target.getLocation()));
		if (claim == null) return true;
		Claim from = instance.getMain().getClaim(SafeChunk.of(source.getBlock()));
		if (from != null && from.getUUID().equals(claim.getUUID())) return true;
		if (target instanceof Player) return claim.getPermission("Pvp", "Natural");
		return claim.getPermission("Damages", "Visitors");
	}

	/**
	 * Arrows and other projectiles shot by a dispenser from outside a claim (see {@link #blockShotAllowed}).
	 *
	 * @param event the damage event
	 */
	@EventHandler(ignoreCancelled = true)
	public void onBlockShotDamage(EntityDamageByEntityEvent event) {
		if (!(event.getDamager() instanceof Projectile projectile)) return;
		if (!(projectile.getShooter() instanceof BlockProjectileSource source)) return;
		if (!blockShotAllowed(source, event.getEntity())) event.setCancelled(true);
	}

	/**
	 * Harmful splash potions shot by a dispenser from outside a claim (see {@link #blockShotAllowed}).
	 *
	 * @param event the potion splash event
	 */
	@EventHandler(ignoreCancelled = true)
	public void onBlockShotPotion(PotionSplashEvent event) {
		ThrownPotion thrownPotion = event.getPotion();
		if (!(thrownPotion.getShooter() instanceof BlockProjectileSource source)) return;
		if (!isHarmful(thrownPotion.getEffects())) return;
		for (LivingEntity entity : event.getAffectedEntities()) {
			if (!blockShotAllowed(source, entity)) event.setIntensity(entity, 0.0);
		}
	}

	/**
	 * A lingering potion's cloud thrown by a player: each time it applies, the other players standing where PvP is off
	 * are left out (the splash event only covers the throw itself).
	 * 
	 * @param event the area effect cloud apply event
	 */
	@EventHandler
	public void onCloudApply(AreaEffectCloudApplyEvent event) {
		AreaEffectCloud cloud = event.getEntity();
		if (cloud.getSource() instanceof BlockProjectileSource source) {
			// A dispenser's lingering potion: the same rule as its splash potions
			if (!event.getAffectedEntities().isEmpty() && isHarmful(cloudEffects(cloud))) {
				event.getAffectedEntities().removeIf(entity -> !blockShotAllowed(source, entity));
			}
			return;
		}
		if (!(cloud.getSource() instanceof Player thrower)) return;
		if (thrower.hasPermission("scs.bypass")) return;
		if (event.getAffectedEntities().isEmpty() || !isHarmful(cloudEffects(cloud))) return;
		WorldMode mode = instance.getSettings().getWorldMode(cloud.getWorld().getName());
		event.getAffectedEntities().removeIf(entity -> {
			if (!(entity instanceof Player player) || player.equals(thrower)) return false;
			Claim claim = instance.getMain().getClaim(SafeChunk.of(player.getLocation()));
			if (claim != null) return !claim.getPermission("Pvp", "Natural");
			return mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Pvp");
		});
	}
	
	/**
	 * Handles player damage events to disable claim fly on damage.
	 * @param event the player damage event.
	 */
	@EventHandler
	public void onPlayerDamage(EntityDamageEvent event) {
		if(!(event.getEntity() instanceof Player player)) return;
		if(!player.isOnline() || player.hasMetadata("NPC")) return;
		if(!instance.getSettings().getBooleanSetting("claim-fly-disabled-on-damage")) return;
		CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
    	if(cPlayer != null && cPlayer.getClaimFly()) {
    		instance.getPlayerMain().removePlayerFly(player);
    		instance.getMain().sendMessage(player, instance.getLanguage().getMessage("claim-fly-disabled-on-damage"), instance.getSettings().getSetting("protection-message"));
    	}
	}
	
	/**
	 * Handles PvP settings in claims.
	 * @param event the player hit event.
	 */
	@EventHandler
	public void onPlayerHit(EntityDamageByEntityEvent event) {
	    if(event.isCancelled()) return;
	    if (!(event.getEntity() instanceof Player)) return;

	    Player player = (Player) event.getEntity();
	    // The player behind the damage, not only a hit or a projectile: primed TNT, an end crystal, a potion cloud
	    // or a tamed animal used to hurt players where PvP is off.
	    UUID damagerId = responsiblePlayerId(event);
	    if (damagerId == null || damagerId.equals(player.getUniqueId())) return;
	    Player damager = Bukkit.getPlayer(damagerId); // null for the tamed animal of an offline player
	    Chunk chunk = SafeChunk.of(player.getLocation());
	    WorldMode mode = instance.getSettings().getWorldMode(player.getWorld().getName());
	    
	    Claim claim = instance.getMain().getClaim(chunk);
	    if(claim != null) {
	        if(damager != null && damager.hasPermission("scs.bypass")) return;
	        if(!claim.getPermission("Pvp", "Natural")) {
	            if (damager != null) instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("pvp"), instance.getSettings().getSetting("protection-message"));
	            event.setCancelled(true);
	        }
	    } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Pvp")) {
	    	if (damager != null) instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("pvp-mode"), instance.getSettings().getSetting("protection-message"));
	    	event.setCancelled(true);
        }
	}

    /**
     * Handles creature spawn events to prevent monster spawning in claims.
     * @param event the creature spawn event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
		WorldMode mode = instance.getSettings().getWorldMode(event.getLocation().getWorld().getName());
		Chunk chunk = event.getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(isHostileMob(event.getEntity())) {
				if(!claim.getPermission("Monsters", "Natural")) {
					event.setCancelled(true);
					return;
				}
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Monsters")) {
			if(isHostileMob(event.getEntity())) {
				event.setCancelled(true);
			}
        }
    }
    
    /**
     * Handles player drop items events to prevent player dropping in claims.
     * @param event the drop items event.
     */
    @EventHandler
    public void onPlayerDropItem(PlayerDropItemEvent event) {
    	Chunk chunk = event.getItemDrop().getLocation().getChunk();
    	Player player = event.getPlayer();
    	WorldMode mode = instance.getSettings().getWorldMode(player.getWorld().getName());
    	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("ItemsDrop", player)) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("itemsdrop"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("ItemsDrop")) {
        	event.setCancelled(true);
        	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("itemsdrop-mode"), instance.getSettings().getSetting("protection-message"));
        }
    }
    
    /**
     * Handles player portal events to prevent player using portals in claims.
     * 
     * @param event The PlayerPortalEvent event.
     */
    @EventHandler
    public void onPlayerUsePortal(PlayerPortalEvent event) {
    	Chunk chunk = SafeChunk.of(event.getFrom());
    	Player player = event.getPlayer();
    	WorldMode mode = instance.getSettings().getWorldMode(player.getWorld().getName());
    	
    	// Where the portal leads. PlayerPortalEvent has its own handler list: the teleport handlers, which check bans
    	// and the Enter setting, never see it. By coordinates: the destination can be in another region or world.
    	Location to = event.getTo();
    	if (to != null && to.getWorld() != null) {
    		Claim claimTo = instance.getMain().getClaim(SafeChunk.of(to));
    		if (claimTo != null) {
    			if (instance.getMain().checkBan(claimTo, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {
    				event.setCancelled(true);
    				instance.getMain().sendMessage(player, instance.getLanguage().getMessage("player-banned"), instance.getSettings().getSetting("protection-message"));
    				return;
    			}
    			if (!claimTo.getPermissionForPlayer("Enter", player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {
    				event.setCancelled(true);
    				instance.getMain().sendMessage(player, instance.getLanguage().getMessage("enter"), instance.getSettings().getSetting("protection-message"));
    				return;
    			}
    		}
    	}
    	
    	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Portals", player)) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("portals"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Portals")) {
        	event.setCancelled(true);
        	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("portals-mode"), instance.getSettings().getSetting("protection-message"));
        }
    }
	
    /**
     * Handles entity explosion events to prevent explosions in claims.
     * 
     * @param event The EntityExplodeEvent event.
     */
    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getLocation().getWorld().getName());
        Iterator<Block> blockIterator = event.blockList().iterator();
        while (blockIterator.hasNext()) {
            Block block = blockIterator.next();
            Chunk chunk = SafeChunk.of(block);
            if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
                blockIterator.remove();
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
            	blockIterator.remove();
            }
        }
        if (isWindCharge(event.getEntity())) {
        	Projectile wind = (Projectile) event.getEntity();
        	if(wind.getShooter() instanceof Player player) {
        		Chunk chunk = SafeChunk.of(event.getEntity().getLocation());
        		if(instance.getMain().checkIfClaimExists(chunk)) {
        			Claim claim = instance.getMain().getClaim(chunk);
        			if(!claim.getPermissionForPlayer("Windcharges", player)) {
        				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("windcharges"), instance.getSettings().getSetting("protection-message"));
                        event.getEntity().getNearbyEntities(5, 5, 5).forEach(entity -> {
                        	entity.setVelocity(new Vector(0, 0, 0));
                        });
        			}
        		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Windcharges")) {
    				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("windcharges-mode"), instance.getSettings().getSetting("protection-message"));
                    event.getEntity().getNearbyEntities(5, 5, 5).forEach(entity -> {
                    	entity.setVelocity(new Vector(0, 0, 0));
                    });
        		}
        		return;
        	}
    		return;
        }
    }
    
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWitherSkullHit(ProjectileHitEvent event) {
        if (event.getEntityType() != EntityType.WITHER_SKULL) return;
        
        WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getWorld().getName());
        boolean shouldCancel = false;

        if (event.getHitBlock() != null) {
            Chunk chunk = SafeChunk.of(event.getHitBlock());
            if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
                shouldCancel = true;
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
                shouldCancel = true;
            }
        }

        if (event.getHitEntity() != null) {
            Chunk chunk = SafeChunk.of(event.getHitEntity().getLocation());
            if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
                shouldCancel = true;
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
                shouldCancel = true;
            }
        }

        if (shouldCancel) {
            WitherSkull skull = (WitherSkull) event.getEntity();
            skull.setCharged(false);
            skull.setYield(0f);
            skull.setIsIncendiary(false);
            // Removed on the thread that owns it: on Folia, the global thread may not touch an entity.
            if (instance.isFolia()) {
            	skull.getScheduler().execute(instance, skull::remove, null, 1);
            } else {
            	instance.executeSync(() -> {
            		skull.remove();
            	});
            }
        }
    }
    
    /**
     * Handles projectile hit events to prevent explosions in claims.
     * @param event the projectile hit event.
     */
    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getWorld().getName());
		if (isWindCharge(event.getEntity())) {
            if (event.getHitBlock() != null) {
            	Block block = event.getHitBlock();
            	Chunk chunk = SafeChunk.of(block.getLocation());
                if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
                	event.setCancelled(true);
                } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
                	event.setCancelled(true);
                }
            }
            if (event.getHitEntity() != null) {
        		Chunk chunk = SafeChunk.of(event.getHitEntity().getLocation());
        		if(instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
        			event.setCancelled(true);
        		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
                	event.setCancelled(true);
                }
            }
        } else if (event.getEntityType() == EntityType.ENDER_PEARL && instance.isFolia()) {
            if (event.getEntity().getShooter() instanceof Player player) {
            	EnderPearl pearl = (EnderPearl) event.getEntity();
            	Location playerLocation = player.getLocation();
                Location pearlLocation = pearl.getLocation();
                
                // The pearl's chunk belongs to the region handling this event: the real chunk, which the arrival
                // effects below (auto-claim, boss bar, fly) keep. The thrower can stand in another region (another
                // dimension even): their chunk only serves lookups, so it is never fetched (issue #98).
                Chunk to = pearlLocation.getChunk();
                Chunk from = SafeChunk.of(playerLocation);
                if (!instance.getMain().checkIfClaimExists(to)) {
                	instance.getBossBars().disableBossBar(player);
                	return;
                }

                UUID playerId = player.getUniqueId();
                CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);
                if(cPlayer == null) return;
                
                String ownerTO = instance.getMain().getOwnerInClaim(to);
                String ownerFROM = instance.getMain().getOwnerInClaim(from);
                
                Claim claim = instance.getMain().getClaim(to);
                if(claim != null) {
        	        if (instance.getMain().checkBan(claim, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {
        	            cancelTeleport(event, player, "player-banned");
        	            return;
        	        }
        	        
        	        if (!claim.getPermissionForPlayer("Enter",player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {
        	            cancelTeleport(event, player, "enter");
        	            return;
        	        }
        	
        	        if (!instance.getPlayerMain().checkPermPlayer(player, "scs.bypass") && !claim.getPermissionForPlayer("Teleportations",player)) {
        	            cancelTeleport(event, player, "teleportations");
        	            return;
        	        }
                }
                
                instance.getBossBars().activeBossBar(player, to);
                handleAutoFly(player, cPlayer, to, ownerTO);
                handleWeatherSettings(player, to, from);
                
                String world = player.getWorld().getName();

                if (!ownerTO.equals(ownerFROM)) {
                    handleEnterLeaveMessages(player, to, from, ownerTO, ownerFROM);
                    if (cPlayer.getClaimAuto().equals("addchunk")) {
                        handleAutoAddChunk(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("delchunk")) {
                        handleAutoDelChunk(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("claim")) {
                        handleAutoClaim(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("unclaim")) {
                        handleAutoUnclaim(player, cPlayer, to, world);
                    }
                }

                if (cPlayer.getClaimAutomap()) {
                	handleAutoMap(player, cPlayer, to, world);
                }
            }
        }
    }
    
    /**
     * Handles block explosion events to prevent explosions in claims.
     * @param event the block explosion event.
     */
    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getWorld().getName());
        Iterator<Block> blockIterator = event.blockList().iterator();
        while (blockIterator.hasNext()) {
            Block block = blockIterator.next();
            Chunk chunk = block.getLocation().getChunk();
            if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
                blockIterator.remove();
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
            	blockIterator.remove();
            }
        }
    }
	
    /**
     * Handles entity change block events to prevent wither or wither skulls from changing blocks in claims.
     * @param event the entity change block event.
     */
    @EventHandler
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
    	WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getLocation().getWorld().getName());
        if (event.getEntityType() == EntityType.WITHER || event.getEntityType() == EntityType.WITHER_SKULL) {
            Block block = event.getBlock();
            Chunk chunk = block.getLocation().getChunk();
            if (instance.getMain().checkIfClaimExists(chunk) && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
            	event.setCancelled(true);
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Explosions")) {
            	event.setCancelled(true);
            }
        }

    }
	
    /**
     * Handles block break events to prevent destruction in claims.
     * @param event the block break event.
     */
    @EventHandler(priority = EventPriority.LOWEST)
	public void onPlayerBreak(BlockBreakEvent event){
		Player player = event.getPlayer();
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		Chunk chunk = event.getBlock().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Destroy", player) && !instance.getSettings().isBreakBlockIgnore(event.getBlock().getType())) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
				return;
			}
			if(instance.getSettings().isSpecialBlock(event.getBlock().getType()) && !claim.getPermissionForPlayer("SpecialBlocks", player)) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("specialblocks"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
			if(!instance.getSettings().getSettingSRC("Destroy")) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
				return;
			}
			if(instance.getSettings().isSpecialBlock(event.getBlock().getType()) && !instance.getSettings().getSettingSRC("SpecialBlocks")) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("specialblocks-mode"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		}
	}
	
    /**
     * Handles vehicle damage events to prevent destruction of vehicles in claims.
     * @param event the vehicle damage event.
     */
    @EventHandler(priority = EventPriority.LOWEST)
	public void onVehicleDamage(VehicleDamageEvent event){
		Entity damager = event.getAttacker();
		if(damager == null) return;
		WorldMode mode = instance.getSettings().getWorldMode(damager.getLocation().getWorld().getName());
		Chunk chunk = event.getVehicle().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			if(damager instanceof Player) {
				Player player = (Player) damager;
				if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
				Claim claim = instance.getMain().getClaim(chunk);
				if(!claim.getPermissionForPlayer("Destroy", player)) {
					event.setCancelled(true);
					instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
					return;
				}
				return;
			}
			if(!instance.getMain().canPermCheck(chunk, "Destroy", "Visitors")) {
				event.setCancelled(true);
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Destroy")) {
			if(damager instanceof Player player) {
				if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
				return;
			}
			event.setCancelled(true);
		}

	}
	
    /**
     * Handles block place events to prevent building in claims.
     * @param event the block place event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPlayerPlace(BlockPlaceEvent event){
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Block block = event.getBlock();
		Chunk chunk = SafeChunk.of(block.getLocation());
		
	    if (block.getBlockData() instanceof Bed bed) {
	        if (!instance.getSettings().isPlaceBlockIgnore(block.getType())) {
	            BlockFace facing = bed.getFacing();
	            Block adjacentBlock = block.getRelative(facing);
	            Chunk adjacentChunk = SafeChunk.of(adjacentBlock);

	            if (!chunk.equals(adjacentChunk)) {
	                if (instance.getMain().checkIfClaimExists(adjacentChunk) &&
	                    !instance.getMain().sameClaimOwner(chunk, adjacentChunk)) {
	                    Claim claim = instance.getMain().getClaim(adjacentChunk);
	                    if (!claim.getPermissionForPlayer("Build", player)) {
	                        event.setCancelled(true);
	                        instance.getMain().sendMessage(player, instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
	                        return;
	                    }
	                } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
                        event.setCancelled(true);
                        instance.getMain().sendMessage(player, instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
                        return;
	                }
	            }
	        }
	    }
		
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Build", player) && !instance.getSettings().isPlaceBlockIgnore(block.getType())) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
            event.setCancelled(true);
            instance.getMain().sendMessage(player, instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
            return;
		}
		
		// A chest that joins one across a chunk border shares its inventory: from their own half the placer would
		// open the other, and a hopper under their half would drain it. Joining needs what opening that half needs.
		if (block.getBlockData() instanceof org.bukkit.block.data.type.Chest chestData
				&& chestData.getType() != org.bukkit.block.data.type.Chest.Type.SINGLE) {
			Block partner = block.getRelative(partnerFace(chestData));
			if ((partner.getX() >> 4) != (block.getX() >> 4) || (partner.getZ() >> 4) != (block.getZ() >> 4)) {
				Claim partnerClaim = instance.getMain().getClaim(SafeChunk.of(partner));
				if (partnerClaim != null && !partnerClaim.getPermissionForPlayer("InteractBlocks", player)
						&& instance.getSettings().isRestrictedContainer(block)) { // both halves are the same block
					event.setCancelled(true);
					instance.getMain().sendMessage(player, instance.getLanguage().getMessage("interactblocks"), instance.getSettings().getSetting("protection-message"));
				}
			}
		}
	}
	
	/**
	 * The side a chest half's other half is on (Minecraft's ChestBlock.getConnectedDirection).
	 * 
	 * @param chest the chest half
	 * @return the side of the other half
	 */
	private static BlockFace partnerFace(org.bukkit.block.data.type.Chest chest) {
		boolean left = chest.getType() == org.bukkit.block.data.type.Chest.Type.LEFT;
		switch (chest.getFacing()) {
			case NORTH: return left ? BlockFace.EAST : BlockFace.WEST;
			case EAST: return left ? BlockFace.SOUTH : BlockFace.NORTH;
			case SOUTH: return left ? BlockFace.WEST : BlockFace.EAST;
			case WEST: return left ? BlockFace.NORTH : BlockFace.SOUTH;
			default: return BlockFace.SELF;
		}
	}
	
	/**
	 * A double chest opened from either half shows both: each half's land is checked (one may stand across the border
	 * of a claim, made before this check existed). Chest boats, chest and hopper minecarts answer to "Entities", like
	 * the click that opens them: a passenger can open them from inside.
	 * 
	 * @param event the inventory open event
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onInventoryOpen(InventoryOpenEvent event) {
		if (event.isCancelled()) return;
		if (!(event.getPlayer() instanceof Player player)) return;
		Inventory inventory = event.getInventory();
		if (inventory instanceof DoubleChestInventory doubleChest) {
			if (instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
			for (Inventory side : new Inventory[] { doubleChest.getLeftSide(), doubleChest.getRightSide() }) {
				Location loc = side == null ? null : side.getLocation();
				if (loc == null || loc.getWorld() == null) continue;
				Claim claim = instance.getMain().getClaim(SafeChunk.of(loc));
				if (claim != null && !claim.getPermissionForPlayer("InteractBlocks", player)
						&& instance.getSettings().isRestrictedContainer(loc.getBlock())) {
					event.setCancelled(true);
					instance.getMain().sendMessage(player, instance.getLanguage().getMessage("interactblocks"), instance.getSettings().getSetting("protection-message"));
					return;
				}
			}
			return;
		}
		InventoryHolder holder = holderOf(inventory);
		if (holder instanceof Vehicle && holder instanceof Entity entity && instance.getSettings().isRestrictedEntity(entity)) {
			if (instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
			Claim claim = instance.getMain().getClaim(SafeChunk.of(entity.getLocation()));
			WorldMode mode = instance.getSettings().getWorldMode(entity.getWorld().getName());
			if (claim != null) {
				if (!claim.getPermissionForPlayer("Entities", player)) {
					event.setCancelled(true);
					instance.getMain().sendMessage(player, instance.getLanguage().getMessage("entities"), instance.getSettings().getSetting("protection-message"));
				}
			} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Entities")) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player, instance.getLanguage().getMessage("entities-mode"), instance.getSettings().getSetting("protection-message"));
			}
		}
	}
	
	/**
	 * A hopper under one half of a double chest pulls from both: the half in a claim of someone else (another owner
	 * than the hopper's land) keeps its items.
	 * 
	 * @param event the inventory move item event
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onInventoryMove(InventoryMoveItemEvent event) {
		if (event.isCancelled()) return;
		// Only a double chest spans two chunks: every other transfer is decided here, at once.
		if (!(event.getSource() instanceof DoubleChestInventory doubleChest)) return;
		Location to = event.getDestination().getLocation();
		if (to == null || to.getWorld() == null) return;
		String worldName = to.getWorld().getName();
		int toX = to.getBlockX() >> 4;
		int toZ = to.getBlockZ() >> 4;
		Claim destination = null;
		boolean destinationRead = false;
		for (Inventory side : new Inventory[] { doubleChest.getLeftSide(), doubleChest.getRightSide() }) {
			Location loc = side == null ? null : side.getLocation();
			if (loc == null) continue;
			int x = loc.getBlockX() >> 4;
			int z = loc.getBlockZ() >> 4;
			if (x == toX && z == toZ) continue;
			Claim claim = instance.getMain().getClaim(worldName, x, z);
			if (claim == null) continue;
			if (!destinationRead) {
				destination = instance.getMain().getClaim(worldName, toX, toZ);
				destinationRead = true;
			}
			if (destination != null && destination.getUUID().equals(claim.getUUID())) continue;
			event.setCancelled(true);
			return;
		}
	}
	
    /**
     * Handles hanging place events to prevent hanging items in claims.
     * @param event the hanging place event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onHangingPlace(HangingPlaceEvent event) {
		if(event.isCancelled()) return;
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Chunk chunk = event.getBlock().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Build", player) && !instance.getSettings().isPlaceBlockIgnore(event.getBlock().getType())) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
			event.setCancelled(true);
			instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
		}
	}
	
    /**
     * Handles hanging break events to prevent hanging items from being broken by physics in claims.
     * @param event the hanging break event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onHangingBreak(HangingBreakEvent event) {
		Chunk chunk = event.getEntity().getLocation().getChunk();
		WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getLocation().getWorld().getName());
		if(instance.getMain().checkIfClaimExists(chunk)) {
			if(event.getCause() == HangingBreakEvent.RemoveCause.PHYSICS && !instance.getMain().canPermCheck(chunk, "Destroy", "Visitors")) {
				event.setCancelled(true);
			} else if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION && !instance.getMain().canPermCheck(chunk, "Explosions", "Natural")) {
				event.setCancelled(true);
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
			if(event.getCause() == HangingBreakEvent.RemoveCause.PHYSICS && !instance.getSettings().getSettingSRC("Destroy")) {
				event.setCancelled(true);
			} else if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION && !instance.getSettings().getSettingSRC("Explosions")) {
				event.setCancelled(true);
			}
		}

	}
	
    /**
     * Handles hanging break by entity events to prevent hanging items from being broken by players in claims.
     * @param event the hanging break by entity event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onHangingBreakByEntity(HangingBreakByEntityEvent event) {
        // Every hanging entity: leash knots too (breaking one frees the animals tied to it).
        	WorldMode mode = instance.getSettings().getWorldMode(event.getEntity().getLocation().getWorld().getName());
        	Chunk chunk = SafeChunk.of(event.getEntity().getLocation());
        	if(instance.getMain().checkIfClaimExists(chunk)) {
                if (event.getRemover() instanceof Player player) {
                	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
                	Claim claim = instance.getMain().getClaim(chunk);
                	if(!claim.getPermissionForPlayer("Destroy", player)) {
                		event.setCancelled(true);
                		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
                		return;
                	}
                    return;
                }
               	if(!instance.getMain().canPermCheck(chunk, "Destroy", "Visitors")) {
            		event.setCancelled(true);
            		return;
            	}
        	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Destroy")) {
        		if (event.getRemover() instanceof Player player) {
        			if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
            		event.setCancelled(true);
            		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
            		return;
        		}
        		event.setCancelled(true);
        	}
    }
	
    /**
     * Handles bucket empty events to prevent liquid placement in claims.
     * @param event the bucket empty event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onBucketUse(PlayerBucketEmptyEvent event) {
		if(event.isCancelled()) return;
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Chunk chunk = event.getBlock().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Build", player) && !instance.getSettings().isPlaceBlockIgnore(event.getBlock().getType())) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
			event.setCancelled(true);
			instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
		}
    }
	
    /**
     * Handles bucket fill events to prevent liquid removal in claims.
     * @param event the bucket fill event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onBucketUse(PlayerBucketFillEvent event) {
		if(event.isCancelled()) return;
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Chunk chunk = event.getBlock().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Destroy", player) && !instance.getSettings().isBreakBlockIgnore(event.getBlock().getType())) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Destroy")) {
			event.setCancelled(true);
			instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
		}

    }
	
	/**
	 * Handles the player fish event.
	 * 
	 * @param event the player fish event.
	 */
	@EventHandler
	public void onPlayerFish(PlayerFishEvent event) {
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		if(event.getCaught() instanceof Entity) {
			Entity entity = event.getCaught();
			if(entity != null) {
				Chunk chunk = entity.getLocation().getChunk();
				if(instance.getMain().checkIfClaimExists(chunk)) {
					Claim claim = instance.getMain().getClaim(chunk);
					if(!claim.getPermissionForPlayer("Entities", player)) {
						event.setCancelled(true);
		        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities"), instance.getSettings().getSetting("protection-message"));
		        		return;
					}
				} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Entities")) {
					event.setCancelled(true);
					instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities-mode"), instance.getSettings().getSetting("protection-message"));
				}
			}
		}

	}
	
    /**
     * Handles entity place events to prevent entity placement in claims.
     * @param event the entity place event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onEntityPlace(EntityPlaceEvent event) {
		if(event.isCancelled()) return;
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Chunk chunk = event.getBlock().getLocation().getChunk();
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("Build", player)) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
			event.setCancelled(true);
			instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
		}
	}
	
    /**
     * Handles player interact events to prevent interactions with blocks and items in claims.
     * @param event the player interact event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
		Player player = event.getPlayer();
		if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
		Block block = event.getClickedBlock();
		Chunk chunk;
		if(block == null) {
			chunk = player.getLocation().getChunk();
		} else {
			chunk = block.getLocation().getChunk();
		}
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
	        if ((event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.LEFT_CLICK_BLOCK)) {
	            Material mat = event.getClickedBlock().getType();
	            if (mat.name().contains("BUTTON") && !claim.getPermissionForPlayer("Buttons", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("buttons"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("TRAPDOOR") && !claim.getPermissionForPlayer("Trapdoors", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("trapdoors"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("DOOR") && !claim.getPermissionForPlayer("Doors", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("doors"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("FENCE_GATE") && !claim.getPermissionForPlayer("Fencegates", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("fencegates"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.LEVER) && !claim.getPermissionForPlayer("Levers", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("levers"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.REPEATER) && !claim.getPermissionForPlayer("RepeatersComparators", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("repeaters"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.COMPARATOR) && !claim.getPermissionForPlayer("RepeatersComparators", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("comparators"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.BELL) && !claim.getPermissionForPlayer("Bells", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("bells"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            // Lighting the TNT destroys it, even when the items that do it are allowed
	            if (lightsTnt(event, mat) && !claim.getPermissionForPlayer("Destroy", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            // A spawn egg on a spawner changes what it spawns: as building there
	            if (eggOnSpawner(event, mat) && !claim.getPermissionForPlayer("Build", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if(!claim.getPermissionForPlayer("InteractBlocks", player)) {
	            	// The list, and every container it does not name (copper chests as they weather, shelves...)
	            	if(instance.getSettings().isRestrictedContainer(block)) {
                        event.setCancelled(true);
                        instance.getMain().sendMessage(player,instance.getLanguage().getMessage("interactblocks"), instance.getSettings().getSetting("protection-message"));
                        return;
	            	}
	            }
	            if(!claim.getPermissionForPlayer("Items", player)) {
	                Material item = event.getMaterial();
	                if(instance.getSettings().isRestrictedItem(item)) {
                        event.setCancelled(true);
                        instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items"), instance.getSettings().getSetting("protection-message"));
                        return;
	                }
	            }
	            return;
	        }
	        if (event.getAction() == Action.PHYSICAL) {
	        	if(block != null && block.getType().name().contains("PRESSURE_PLATE") && !claim.getPermissionForPlayer("Plates", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("plates"), instance.getSettings().getSetting("protection-message"));
	                return;
	        	}
	        	if (block.getType() == Material.TRIPWIRE && !claim.getPermissionForPlayer("Tripwires", player)) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("tripwires"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	        	// Jumping on turtle eggs breaks them
	        	if (block.getType() == Material.TURTLE_EGG && !claim.getPermissionForPlayer("Destroy", player)) {
	        		event.setCancelled(true);
	        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
	        	    return;
	        	}
	        }
	        if(!claim.getPermissionForPlayer("Items", player)) {
                Material item = event.getMaterial();
                if(instance.getSettings().isRestrictedItem(item)) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
	        }
	        return;
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
	        if ((event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.LEFT_CLICK_BLOCK)) {
	            Material mat = event.getClickedBlock().getType();
	            if (mat.name().contains("BUTTON") && !instance.getSettings().getSettingSRC("Buttons")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("buttons-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("TRAPDOOR") && !instance.getSettings().getSettingSRC("Trapdoors")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("trapdoors-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("DOOR") && !instance.getSettings().getSettingSRC("Doors")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("doors-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.name().contains("FENCE_GATE") && !instance.getSettings().getSettingSRC("Fencegates")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("fencegates-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.LEVER) && !instance.getSettings().getSettingSRC("Levers")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("levers-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.REPEATER) && !instance.getSettings().getSettingSRC("RepeatersComparators")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("repeaters-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.COMPARATOR) && !instance.getSettings().getSettingSRC("RepeatersComparators")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("comparators-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (mat.equals(Material.BELL) && !instance.getSettings().getSettingSRC("Bells")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("bells-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (lightsTnt(event, mat) && !instance.getSettings().getSettingSRC("Destroy")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if (eggOnSpawner(event, mat) && !instance.getSettings().getSettingSRC("Build")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	            if(!instance.getSettings().getSettingSRC("InteractBlocks")) {
	            	if(instance.getSettings().isRestrictedContainer(block)) {
                        event.setCancelled(true);
                        instance.getMain().sendMessage(player,instance.getLanguage().getMessage("interactblocks-mode"), instance.getSettings().getSetting("protection-message"));
                        return;
	            	}
	            }
	            if(!instance.getSettings().getSettingSRC("Items")) {
	                Material item = event.getMaterial();
	                if(instance.getSettings().isRestrictedItem(item)) {
                        event.setCancelled(true);
                        instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items-mode"), instance.getSettings().getSetting("protection-message"));
                        return;
	                }
	            }
	            return;
	        }
	        if (event.getAction() == Action.PHYSICAL) {
	        	if(block != null && block.getType().name().contains("PRESSURE_PLATE") && !instance.getSettings().getSettingSRC("Plates")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("plates-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	        	}
	        	if (block.getType() == Material.TRIPWIRE && !instance.getSettings().getSettingSRC("Tripwires")) {
	            	event.setCancelled(true);
	            	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("tripwires-mode"), instance.getSettings().getSetting("protection-message"));
	                return;
	            }
	        	if (block.getType() == Material.TURTLE_EGG && !instance.getSettings().getSettingSRC("Destroy")) {
	        		event.setCancelled(true);
	        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
	        	    return;
	        	}
	        }
	        if(!instance.getSettings().getSettingSRC("Items")) {
                Material item = event.getMaterial();
                if(instance.getSettings().isRestrictedItem(item)) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items-mode"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
	        }
	        return;
		}
    }
	
    /**
     * Handles player interact entity events to prevent entity interactions in claims.
     * @param event the player interact entity event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteractEntity(PlayerInteractAtEntityEvent event) {
    	Player player = event.getPlayer();
    	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(event.getRightClicked().getLocation().getWorld().getName());
		Chunk chunk = event.getRightClicked().getLocation().getChunk();
        if(instance.getMain().checkIfClaimExists(chunk)) {
        	Claim claim = instance.getMain().getClaim(chunk);
        	Entity entity = event.getRightClicked();
        	EntityType e = event.getRightClicked().getType();
        	if(!instance.getSettings().isRestrictedEntity(event.getRightClicked())) return;
        	if(!claim.getPermissionForPlayer("Entities", player)) {
        		event.setCancelled(true);
        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities"), instance.getSettings().getSetting("protection-message"));
        		return;
        	}
        	
            ItemStack itemInHand = player.getInventory().getItem(event.getHand());
            if (itemInHand != null) {
            	if(!instance.getSettings().isRestrictedItem(itemInHand.getType())) return;
            	Claim claim2 = instance.getMain().getClaim(entity.getLocation().getChunk());
            	if(claim2 == null) return;
                if (!claim.getPermissionForPlayer("Items", player)) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
            }
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
        	EntityType e = event.getRightClicked().getType();
        	if(!instance.getSettings().isRestrictedEntity(event.getRightClicked())) return;
        	if(!instance.getSettings().getSettingSRC("Entities")) {
        		event.setCancelled(true);
        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities-mode"), instance.getSettings().getSetting("protection-message"));
        		return;
        	}
        	
            ItemStack itemInHand = player.getInventory().getItem(event.getHand());
            if (itemInHand != null) {
            	if(!instance.getSettings().isRestrictedItem(itemInHand.getType())) return;
                if (!instance.getSettings().getSettingSRC("Items")) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items-mode"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
            }
        }
    }
	
    /**
     * Handles secondary player interact entity events to prevent entity interactions in claims.
     * @param event the player interact entity event.
     */
	@EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteractEntity2(PlayerInteractEntityEvent event) {
    	Player player = event.getPlayer();
    	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		WorldMode mode = instance.getSettings().getWorldMode(event.getRightClicked().getLocation().getWorld().getName());
		Chunk chunk = event.getRightClicked().getLocation().getChunk();
        if(instance.getMain().checkIfClaimExists(chunk)) {
        	Claim claim = instance.getMain().getClaim(chunk);
        	Entity entity = event.getRightClicked();
        	EntityType e = event.getRightClicked().getType();
        	if(!instance.getSettings().isRestrictedEntity(event.getRightClicked())) return;
        	if(!claim.getPermissionForPlayer("Entities", player)) {
        		event.setCancelled(true);
        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities"), instance.getSettings().getSetting("protection-message"));
        		return;
        	}
        	
            ItemStack itemInHand = player.getInventory().getItem(event.getHand());
            if (itemInHand != null) {
            	if(!instance.getSettings().isRestrictedItem(itemInHand.getType())) return;
            	Claim claim2 = instance.getMain().getClaim(entity.getLocation().getChunk());
            	if(claim2 == null) return;
                if (!claim.getPermissionForPlayer("Items", player)) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
            }
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
        	EntityType e = event.getRightClicked().getType();
        	if(!instance.getSettings().isRestrictedEntity(event.getRightClicked())) return;
        	if(!instance.getSettings().getSettingSRC("Entities")) {
        		event.setCancelled(true);
        		instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities-mode"), instance.getSettings().getSetting("protection-message"));
        		return;
        	}
        	
            ItemStack itemInHand = player.getInventory().getItem(event.getHand());
            if (itemInHand != null) {
            	if(!instance.getSettings().isRestrictedItem(itemInHand.getType())) return;
                if (!instance.getSettings().getSettingSRC("Items")) {
                    event.setCancelled(true);
                    instance.getMain().sendMessage(player,instance.getLanguage().getMessage("items-mode"), instance.getSettings().getSetting("protection-message"));
                    return;
                }
            }
        }
    }
	
    /**
     * Handles liquid flow events to prevent liquids from flowing into claims.
     * @param event the block from-to event.
     */
	@EventHandler
    public void onLiquidFlow(BlockFromToEvent event) {
    	Block block = event.getBlock();
    	Block toBlock = event.getToBlock();
    	// Within one chunk nothing crosses a border: most flows end here, before anything is built.
    	if ((block.getX() >> 4) == (toBlock.getX() >> 4) && (block.getZ() >> 4) == (toBlock.getZ() >> 4)) return;
    	Chunk chunk = SafeChunk.of(toBlock);
    	WorldMode mode = instance.getSettings().getWorldMode(toBlock.getWorld().getName());
    	if(instance.getMain().checkIfClaimExists(chunk)) {
    		if(instance.getMain().sameClaimOwner(chunk, SafeChunk.of(block.getLocation()))) return;
    		if(instance.getMain().canPermCheck(chunk, "Liquids", "Natural")) return;
            if (block.isLiquid()) {
                if (toBlock.getBlockData() instanceof Waterlogged) {
                    Waterlogged waterlogged = (Waterlogged) toBlock.getBlockData();
                    if (waterlogged.isWaterlogged()) {
                        event.setCancelled(true);
                        return;
                    }
                }
                if (toBlock.isEmpty() || toBlock.isPassable()) {
                    event.setCancelled(true);
                }
            } else {
                if (block.getBlockData() instanceof Waterlogged) {
                    Waterlogged waterlogged = (Waterlogged) block.getBlockData();
                    if (waterlogged.isWaterlogged()) {
                        event.setCancelled(true);
                        return;
                    }
                }
                if (toBlock.isEmpty() || toBlock.isPassable()) {
                    event.setCancelled(true);
                }
            }
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Liquids")) {
    		if (block.isLiquid()) {
                if (toBlock.getBlockData() instanceof Waterlogged) {
                    Waterlogged waterlogged = (Waterlogged) toBlock.getBlockData();
                    if (waterlogged.isWaterlogged()) {
                        event.setCancelled(true);
                        return;
                    }
                }
                if (toBlock.isEmpty() || toBlock.isPassable()) {
                    event.setCancelled(true);
                }
            } else {
                if (block.getBlockData() instanceof Waterlogged) {
                    Waterlogged waterlogged = (Waterlogged) block.getBlockData();
                    if (waterlogged.isWaterlogged()) {
                        event.setCancelled(true);
                        return;
                    }
                }
                if (toBlock.isEmpty() || toBlock.isPassable()) {
                    event.setCancelled(true);
                }
            }
    	}
    }
    
    /**
     * Handles block dispense events to prevent redstone interactions across claim boundaries.
     * @param event the block dispense event.
     */
	@EventHandler
    public void onDispense(BlockDispenseEvent event) {
    	Block block = event.getBlock();
    	// Only a dispenser near a chunk's edge reaches into, or is powered from, another chunk: its neighbours,
    	// the diagonal ones included, are at most two blocks away.
    	int lx = block.getX() & 15;
    	int lz = block.getZ() & 15;
    	if (lx > 1 && lx < 14 && lz > 1 && lz < 14) return;
    	if(hasCrossChunkRedstoneSourceAndNeedBlock(block)) {
    		event.setCancelled(true);
    		return;
    	}
    	if (!(block.getBlockData() instanceof Directional directional)) return;
    	Chunk targetChunk = SafeChunk.of(block.getRelative(directional.getFacing()));
    	if(SafeChunk.of(block).equals(targetChunk)) return;
    	WorldMode mode = instance.getSettings().getWorldMode(block.getLocation().getWorld().getName());
    	if(instance.getMain().checkIfClaimExists(targetChunk)) {
    		if(instance.getMain().sameClaimOwner(SafeChunk.of(block.getLocation()), targetChunk)) return;
    		if(!instance.getMain().canPermCheck(targetChunk, "Redstone", "Natural")) {
    			event.setCancelled(true);
    		}
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Redstone")) {
    		event.setCancelled(true);
    	}
    }
	
	@EventHandler
	public void onRedstoneChange(BlockRedstoneEvent event) {
	    if (event.getNewCurrent() <= 0) return;
	    Block targetBlock = event.getBlock();
	    // Only a block on a chunk's edge has a neighbour in another chunk: the others end here, before anything is built.
	    int lx = targetBlock.getX() & 15;
	    int lz = targetBlock.getZ() & 15;
	    if (lx != 0 && lx != 15 && lz != 0 && lz != 15) return;
	    Chunk targetChunk = SafeChunk.of(targetBlock);
	    WorldMode mode = instance.getSettings().getWorldMode(targetBlock.getWorld().getName());
	    for (BlockFace face : REDSTONE_FACES) {
	        Block neighbor = targetBlock.getRelative(face);
	        if (neighbor.getType() == Material.AIR) continue;
	        if (!SafeChunk.of(neighbor).equals(targetChunk)) {
                if (instance.getMain().checkIfClaimExists(targetChunk)) {
                	if(instance.getMain().sameClaimOwner(SafeChunk.of(neighbor), targetChunk)) return;
                	if(!instance.getMain().canPermCheck(targetChunk, "Redstone", "Natural")) {
                		event.setNewCurrent(0);
                	}
                } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Redstone")) {
                	event.setNewCurrent(0);
                }
	            return;
	        }
	    }
	}
    
    /**
     * Handles piston extend events to prevent pistons from moving blocks across claim boundaries.
     * @param event the block piston extend event.
     */
	@EventHandler
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!canPistonMoveBlocks(event.getBlock(), event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    /**
     * Handles piston retract events to prevent pistons from moving blocks across claim boundaries.
     * @param event the block piston retract event.
     */
	@EventHandler
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!canPistonMoveBlocks(event.getBlock(), event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }
    
    /**
     * Handles frost walker events to prevent frost walker enchantment from creating frosted ice in claims.
     * @param event the entity block form event.
     */
    @EventHandler
    public void onFrostWalkerUse(EntityBlockFormEvent event) {
    	Chunk chunk = event.getBlock().getLocation().getChunk();
    	WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getLocation().getWorld().getName());
    	if(instance.getMain().checkIfClaimExists(chunk)) {
        	Claim claim = instance.getMain().getClaim(chunk);
            if (event.getNewState().getType() == Material.FROSTED_ICE) {
                Entity entity = event.getEntity();
                if (entity instanceof Player) {
                    Player player = (Player) entity;
                    if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
                    if(claim.getPermissionForPlayer("FrostWalker", player)) return;
                    ItemStack boots = player.getInventory().getBoots();
                    if (boots != null && boots.containsEnchantment(Enchantment.FROST_WALKER)) {
                    	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("frostwalker"), instance.getSettings().getSetting("protection-message"));
                        event.setCancelled(true);
                    }
                }
            }
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Frostwalker")) {
            if (event.getNewState().getType() == Material.FROSTED_ICE) {
                Entity entity = event.getEntity();
                if (entity instanceof Player) {
                    Player player = (Player) entity;
                    if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
                    ItemStack boots = player.getInventory().getBoots();
                    if (boots != null && boots.containsEnchantment(Enchantment.FROST_WALKER)) {
                    	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("frostwalker-mode"), instance.getSettings().getSetting("protection-message"));
                        event.setCancelled(true);
                    }
                }
            }
    	}

    }
    
    /**
     * Handles block spread events to prevent fire spread in claims.
     * @param event the block spread event.
     */
    @EventHandler
    public void onBlockSpread(BlockSpreadEvent event) {
        if (event.getNewState().getType() == Material.FIRE) {
            Chunk chunk = event.getBlock().getLocation().getChunk();
            WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getLocation().getWorld().getName());
            if(instance.getMain().checkIfClaimExists(chunk)) {
                if(instance.getMain().canPermCheck(chunk, "Firespread", "Natural")) return;
                event.setCancelled(true);
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Firespread")) {
            	event.setCancelled(true);
            }
        }
    }
    
    /**
     * Handles block ignite events to prevent fire spread in claims.
     * @param event the block ignite event.
     */
    @EventHandler
    public void onBlockIgnite(BlockIgniteEvent event) {
        Chunk chunk = event.getBlock().getLocation().getChunk();
        WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getLocation().getWorld().getName());
        if(instance.getMain().checkIfClaimExists(chunk)) {
            Claim claim = instance.getMain().getClaim(chunk);
            Player player = event.getPlayer();
            if(player != null) {
            	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    			if(!claim.getPermissionForPlayer("Build", player)) {
    				event.setCancelled(true);
    				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
    				return;
    			}
    			return;
            }
            if(instance.getMain().canPermCheck(chunk, "Firespread", "Natural")) return;
            event.setCancelled(true);
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
            Player player = event.getPlayer();
            if(player != null) {
            	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    			if(!instance.getSettings().getSettingSRC("Build")) {
    				event.setCancelled(true);
    				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
    				return;
    			}
    			return;
            }
            if(!instance.getSettings().getSettingSRC("Firespread")) {
            	event.setCancelled(true);
            }
        }
    }
    
    /**
     * Handles block burn events to prevent fire spread in claims.
     * @param event the block burn event.
     */
    @EventHandler
    public void onBlockBurn(BlockBurnEvent event) {
        Chunk chunk = event.getBlock().getLocation().getChunk();
        WorldMode mode = instance.getSettings().getWorldMode(event.getBlock().getLocation().getWorld().getName());
        if(instance.getMain().checkIfClaimExists(chunk)) {
            if(instance.getMain().canPermCheck(chunk, "Firespread", "Natural")) return;
            event.setCancelled(true);
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Firespread")) {
        	event.setCancelled(true);
        }

    }
    
    /**
     * Handles entity damage by entity events to prevent damage to armor stands, item frames, and glow item frames in claims.
     * @param event the entity damage by entity event.
     */
    @EventHandler
    public void onEntityDamageByEntity2(EntityDamageByEntityEvent event) {
    	Entity entity = event.getEntity();
    	if(entity instanceof ArmorStand || entity instanceof ItemFrame || entity instanceof GlowItemFrame) {
            Entity damager = event.getDamager();
            WorldMode mode = instance.getSettings().getWorldMode(damager.getLocation().getWorld().getName());
            Chunk chunk = entity.getLocation().getChunk();
            if (instance.getMain().checkIfClaimExists(chunk)) {
                if (damager instanceof Player) {
                	Claim claim = instance.getMain().getClaim(chunk);
                	Player player = (Player) damager;
                	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
                    if (!claim.getPermissionForPlayer("Destroy", player)) {
                    	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
                        event.setCancelled(true);
                    }
                	return;
                }
                if (!instance.getMain().canPermCheck(chunk, "Destroy", "Visitors")) {
                	event.setCancelled(true);
                }
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS) {
                if (damager instanceof Player) {
                	Player player = (Player) damager;
                	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
                    if (!instance.getSettings().getSettingSRC("Destroy")) {
                    	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
                        event.setCancelled(true);
                    }
                	return;
                }
                if (!instance.getSettings().getSettingSRC("Destroy")) {
                	event.setCancelled(true);
                }
            }
        }
    }
    
    /**
     * Handles entity damage by entity events to prevent damage to non-player, non-monster, non-armor stand, non-item frame entities in claims.
     * @param event the entity damage by entity event.
     */
    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player || entity instanceof Monster || entity instanceof ArmorStand || entity instanceof ItemFrame) return;
        // The player behind the damage, not only a hit or a projectile: primed TNT, an end crystal, a potion cloud
        // or a tamed animal used to kill the claim's animals.
        UUID damagerId = responsiblePlayerId(event);
        if (damagerId == null) return;
        Player damager = Bukkit.getPlayer(damagerId); // null for the tamed animal of an offline player
        if (damager != null && instance.getPlayerMain().checkPermPlayer(damager, "scs.bypass")) return;
        Chunk chunk = SafeChunk.of(entity.getLocation());
        WorldMode mode = instance.getSettings().getWorldMode(entity.getWorld().getName());
        Claim claim = instance.getMain().getClaim(chunk);
        if(claim != null) {
        	boolean allowed = damager != null ? claim.getPermissionForPlayer("Damages", damager) : permissionFor(claim, "Damages", damagerId);
        	if (!allowed) {
        		event.setCancelled(true);
        		if (damager != null) instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("damages"), instance.getSettings().getSetting("protection-message"));
        	}
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Damages")) {
        	event.setCancelled(true);
        	if (damager != null) instance.getMain().sendMessage(damager, instance.getLanguage().getMessage("damages-mode"), instance.getSettings().getSetting("protection-message"));
        }
    }
    
    /**
     * Handles vehicle enter events to prevent players from entering restricted vehicles in claims.
     * @param event the vehicle enter event.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleEnter(VehicleEnterEvent event) {
        Entity entity = event.getEntered();
        if (entity instanceof Player) {
            Player player = (Player) entity;
            if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
            WorldMode mode = instance.getSettings().getWorldMode(player.getLocation().getWorld().getName());
            Entity vehicle = event.getVehicle();
            EntityType vehicleType = vehicle.getType();
            if(!instance.getSettings().isRestrictedEntity(vehicle)) return;
        	Chunk chunk = vehicle.getLocation().getChunk();
            if (instance.getMain().checkIfClaimExists(chunk)) {
            	Claim claim = instance.getMain().getClaim(chunk);
            	if(claim.getPermissionForPlayer("Entities", player)) return;
                event.setCancelled(true);
                instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities"), instance.getSettings().getSetting("protection-message"));
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Entities")) {
                event.setCancelled(true);
                instance.getMain().sendMessage(player,instance.getLanguage().getMessage("entities-mode"), instance.getSettings().getSetting("protection-message"));
            }
        }
    }
    
    /**
     * Handles the blocks a player changes without breaking or placing them: farmland trampled, logs stripped, copper
     * scraped or waxed, paths and farmland made, cakes eaten, mud made, an eye set in a frame, turtle eggs and
     * statues. They change the claim's blocks as much as breaking them: "Destroy". A projectile (a decorated pot, a
     * chorus flower or dripstone it breaks, the TNT a burning arrow lights, the fire a water potion puts out) answers
     * for its shooter; one nobody threw needs the claim to let visitors destroy, unless a dispenser of the same owner
     * shot it.
     * @param event the entity change block event.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockChange(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        Block block = event.getBlock();
        Player player;
        Projectile projectile = null;
        if (entity instanceof Player p) {
        	// Vanilla reacting to someone walking by, or to the use the click already allowed: not an action to deny.
        	if (changedByContact(block.getType()) || changedByOwnUse(block.getType())) return;
        	player = p;
        } else if (entity instanceof Projectile proj) {
        	// A wither skull answers to the claim's "Explosions" (onEntityChangeBlock), as before.
        	if (proj instanceof WitherSkull) return;
        	projectile = proj;
        	player = proj.getShooter() instanceof Player shooter ? shooter : null;
        } else {
        	return;
        }
        
        Chunk chunk = SafeChunk.of(block);
        WorldMode mode = instance.getSettings().getWorldMode(block.getWorld().getName());
        Claim claim = instance.getMain().getClaim(chunk);
        if (player != null) {
        	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
            if (claim != null) {
                if(!claim.getPermissionForPlayer("Destroy", player)) {
                	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy"), instance.getSettings().getSetting("protection-message"));
                    event.setCancelled(true);
                }
            } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Destroy")) {
                event.setCancelled(true);
                instance.getMain().sendMessage(player,instance.getLanguage().getMessage("destroy-mode"), instance.getSettings().getSetting("protection-message"));
            }
            return;
        }
        
        if (claim != null) {
        	if (projectile.getShooter() instanceof BlockProjectileSource source) {
        		Claim from = instance.getMain().getClaim(SafeChunk.of(source.getBlock()));
        		if (from != null && from.getUUID().equals(claim.getUUID())) return;
        	}
        	if (!instance.getMain().canPermCheck(chunk, "Destroy", "Visitors")) event.setCancelled(true);
        } else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Destroy")) {
        	event.setCancelled(true);
        }
    }
    
    /**
     * Bone meal used by a player places blocks: grass and flowers, moss over stone, a whole tree. It needs "Build"
     * where it is used; where it spreads into a claim the player may not build in, those blocks are left out.
     * 
     * @param event the block fertilize event
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFertilize(BlockFertilizeEvent event) {
    	if (event.isCancelled()) return;
    	Player player = event.getPlayer();
    	if (player == null) return;
    	if (instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    	Block block = event.getBlock();
    	WorldMode mode = instance.getSettings().getWorldMode(block.getWorld().getName());
    	Claim claim = instance.getMain().getClaim(SafeChunk.of(block));
    	if (claim != null) {
    		if (!claim.getPermissionForPlayer("Build", player)) {
    			event.setCancelled(true);
    			instance.getMain().sendMessage(player, instance.getLanguage().getMessage("build"), instance.getSettings().getSetting("protection-message"));
    			return;
    		}
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Build")) {
    		event.setCancelled(true);
    		instance.getMain().sendMessage(player, instance.getLanguage().getMessage("build-mode"), instance.getSettings().getSetting("protection-message"));
    		return;
    	}
    	String worldName = block.getWorld().getName();
    	event.getBlocks().removeIf(state -> {
    		Claim other = instance.getMain().getClaim(worldName, state.getX() >> 4, state.getZ() >> 4);
    		return other != null && other != claim && !other.getPermissionForPlayer("Build", player);
    	});
    }
    
    /**
     * An arrow or a trident on a button or a pressure plate, an item thrown on a plate, a boat or a ridden mob over a
     * tripwire: the player behind it needs what pressing it themselves needs (a door could be opened from outside the
     * claim that way). Mobs and items nobody threw act as in the game. No message: an arrow lying on a plate presses
     * it every tick.
     * 
     * @param event the entity interact event
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityInteract(EntityInteractEvent event) {
    	if (event.isCancelled()) return;
    	Block block = event.getBlock();
    	String name = block.getType().name();
    	String setting;
    	if (name.contains("PRESSURE_PLATE")) {
    		setting = "Plates";
    	} else if (name.contains("BUTTON")) {
    		setting = "Buttons";
    	} else if (name.equals("TRIPWIRE")) {
    		setting = "Tripwires";
    	} else {
    		return;
    	}
    	UUID playerId = responsiblePlayerId(event.getEntity());
    	if (playerId == null) return;
    	Player player = Bukkit.getPlayer(playerId);
    	if (player != null && instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    	WorldMode mode = instance.getSettings().getWorldMode(block.getWorld().getName());
    	Claim claim = instance.getMain().getClaim(SafeChunk.of(block));
    	if (claim != null) {
    		boolean allowed = player != null ? claim.getPermissionForPlayer(setting, player) : permissionFor(claim, setting, playerId);
    		if (!allowed) event.setCancelled(true);
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC(setting)) {
    		event.setCancelled(true);
    	}
    }
    
    /**
     * A portal made by a player or by what they threw: lit in a frame, or made at the other end when they travel
     * (the destination's frame and platform replace blocks). Where it falls in a claim, it needs "Build" there; made
     * by nobody, it stays out of claims. The End's obsidian platform is left alone: it catches the player arriving.
     * 
     * @param event the portal create event
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortalCreate(PortalCreateEvent event) {
    	if (event.isCancelled()) return;
    	if (event.getReason() == PortalCreateEvent.CreateReason.END_PLATFORM) return;
    	List<BlockState> blocks = event.getBlocks();
    	if (blocks.isEmpty()) return;
    	UUID playerId = responsiblePlayerId(event.getEntity());
    	Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
    	if (player != null && instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    	String worldName = event.getWorld().getName();
    	Set<Long> checked = new HashSet<>();
    	for (BlockState state : blocks) {
    		int x = state.getX() >> 4;
    		int z = state.getZ() >> 4;
    		if (!checked.add(((long) x << 32) ^ (z & 0xffffffffL))) continue;
    		Claim claim = instance.getMain().getClaim(worldName, x, z);
    		if (claim == null) continue;
    		boolean allowed = playerId != null
    				&& (player != null ? claim.getPermissionForPlayer("Build", player) : permissionFor(claim, "Build", playerId));
    		if (!allowed) {
    			event.setCancelled(true);
    			if (player != null) instance.getMain().sendMessage(player, instance.getLanguage().getMessage("portal-create"), instance.getSettings().getSetting("protection-message"));
    			return;
    		}
    	}
    }
    
    /**
     * Taking the book of a lectern answers to "Interact with blocks"; reading it stays free (rules and guides).
     * 
     * @param event the player take lectern book event
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTakeLecternBook(PlayerTakeLecternBookEvent event) {
    	if (event.isCancelled()) return;
    	Player player = event.getPlayer();
    	if (instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
    	if (!instance.getSettings().protectsLecternBooks()) return;
    	Location loc = event.getLectern().getLocation();
    	WorldMode mode = instance.getSettings().getWorldMode(loc.getWorld().getName());
    	Claim claim = instance.getMain().getClaim(SafeChunk.of(loc));
    	if (claim != null) {
    		if (!claim.getPermissionForPlayer("InteractBlocks", player)) {
    			event.setCancelled(true);
    			instance.getMain().sendMessage(player, instance.getLanguage().getMessage("interactblocks"), instance.getSettings().getSetting("protection-message"));
    		}
    	} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("InteractBlocks")) {
    		event.setCancelled(true);
    		instance.getMain().sendMessage(player, instance.getLanguage().getMessage("interactblocks-mode"), instance.getSettings().getSetting("protection-message"));
    	}
    }
    
    /**
     * The claims of a world that was not loaded when the claims were read (a world manager enabled after this
     * plugin) are registered now.
     * 
     * @param event the world load event
     */
    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
    	instance.getMain().loadPendingClaims(event.getWorld());
    }
    
    /**
     * Blocks a player changes by touching or walking on them: redstone ore lighting up, a big dripleaf tilting, powder
     * snow melting under a burning player, brittle or frosted ice cracking.
     */
    private static boolean changedByContact(Material type) {
    	switch (type.name()) {
    		case "REDSTONE_ORE": case "DEEPSLATE_REDSTONE_ORE": case "BIG_DRIPLEAF": case "POWDER_SNOW": case "BRITTLE_ICE": case "FROSTED_ICE":
    			return true;
    		default:
    			return false;
    	}
    }
    
    /**
     * Blocks changed by the very use their click was allowed for: composting (the composter answers to the blocked
     * interact blocks), picking glow berries (as sweet berries).
     */
    private static boolean changedByOwnUse(Material type) {
    	switch (type.name()) {
    		case "COMPOSTER": case "CAVE_VINES": case "CAVE_VINES_PLANT":
    			return true;
    		default:
    			return false;
    	}
    }
    
    /**
     * A wind charge, by its type's name: the type exists since 1.21, and the version string says nothing on 26.x
     * (the protection was off there).
     */
    private static boolean isWindCharge(Entity entity) {
    	return entity != null && entity.getType().name().equals("WIND_CHARGE");
    }
    
    /** A right-click on TNT with what lights it. */
    private static boolean lightsTnt(PlayerInteractEvent event, Material clicked) {
    	if (clicked != Material.TNT || event.getAction() != Action.RIGHT_CLICK_BLOCK) return false;
    	Material item = event.getMaterial();
    	return item == Material.FLINT_AND_STEEL || item == Material.FIRE_CHARGE;
    }
    
    /** A right-click on a spawner (or a trial spawner) with a spawn egg. */
    private static boolean eggOnSpawner(PlayerInteractEvent event, Material clicked) {
    	if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return false;
    	if (clicked != Material.SPAWNER && !clicked.name().equals("TRIAL_SPAWNER")) return false;
    	return event.getMaterial().name().endsWith("_SPAWN_EGG");
    }
    
    /** Whether a potion's effects include a harmful one. */
    private boolean isHarmful(Collection<PotionEffect> effects) {
    	for (PotionEffect effect : effects) {
    		if (NEGATIVE_EFFECTS.contains(effect.getType())) return true;
    	}
    	return false;
    }
    
    /** The effects of a potion cloud: its own, and its base potion's. */
    private static List<PotionEffect> cloudEffects(AreaEffectCloud cloud) {
    	List<PotionEffect> effects = new ArrayList<>(cloud.getCustomEffects());
    	try {
    		PotionType base = cloud.getBasePotionType();
    		if (base != null) effects.addAll(base.getPotionEffects());
    	} catch (LinkageError e) {
    		// Before 1.20.2, the base potion is read through getBasePotionData() (by name: that class is gone since).
    		try {
    			Object data = cloud.getClass().getMethod("getBasePotionData").invoke(cloud);
    			Object type = data == null ? null : data.getClass().getMethod("getType").invoke(data);
    			Object effectType = type == null ? null : type.getClass().getMethod("getEffectType").invoke(type);
    			if (effectType instanceof PotionEffectType t) effects.add(new PotionEffect(t, 1, 0));
    		} catch (ReflectiveOperationException | RuntimeException ignored) {
    		}
    	}
    	return effects;
    }
    
    /**
     * The player behind a damage, by UUID: the one who hits or shoots, threw the potion of a cloud, lit the TNT, made
     * an end crystal explode (the server keeps who), or owns the tamed animal that bites. Null when nobody is.
     */
    private static UUID responsiblePlayerId(EntityDamageByEntityEvent event) {
    	Entity damager = event.getDamager();
    	if (damager instanceof Player player) return player.getUniqueId();
    	if (damager instanceof Projectile projectile) {
    		return projectile.getShooter() instanceof Player shooter ? shooter.getUniqueId() : null;
    	}
    	if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player source) return source.getUniqueId();
    	if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player source) return source.getUniqueId();
    	if (damager instanceof Tameable tameable && tameable.isTamed() && tameable.getOwner() != null) {
    		return tameable.getOwner().getUniqueId();
    	}
    	Player causing = causingPlayer(event);
    	return causing == null ? null : causing.getUniqueId();
    }
    
    /**
     * The player behind an entity, by UUID: itself, a projectile's shooter, an item's thrower, a vehicle's or a
     * mount's rider. Null when nobody is.
     */
    private static UUID responsiblePlayerId(Entity entity) {
    	if (entity == null) return null;
    	if (entity instanceof Player player) return player.getUniqueId();
    	if (entity instanceof Projectile projectile) {
    		return projectile.getShooter() instanceof Player shooter ? shooter.getUniqueId() : null;
    	}
    	if (entity instanceof Item item) return item.getThrower();
    	if (entity instanceof Vehicle || entity instanceof LivingEntity) {
    		for (Entity passenger : entity.getPassengers()) {
    			if (passenger instanceof Player rider) return rider.getUniqueId();
    		}
    	}
    	return null;
    }
    
    /** Whether EntityDamageEvent#getDamageSource exists here (1.20.4 and later). */
    private static final boolean DAMAGE_SOURCE = hasMethod(EntityDamageEvent.class, "getDamageSource");
    
    /** The player the server names as the cause of a damage (the attacker of an end crystal, for one). */
    private static Player causingPlayer(EntityDamageEvent event) {
    	if (!DAMAGE_SOURCE) return null;
    	try {
    		return event.getDamageSource().getCausingEntity() instanceof Player player ? player : null;
    	} catch (Throwable t) {
    		return null;
    	}
    }
    
    private static boolean hasMethod(Class<?> type, String name, Class<?>... parameters) {
    	try {
    		type.getMethod(name, parameters);
    		return true;
    	} catch (NoSuchMethodException | RuntimeException e) {
    		return false;
    	}
    }
    
    /**
     * A claim's setting for a player who may be offline (the owner of a tamed animal, the thrower of an item): the
     * owner has them all, a member has the members' ones, anyone else the visitors' ones.
     */
    private static boolean permissionFor(Claim claim, String permission, UUID playerId) {
    	if (playerId.equals(claim.getUUID())) return true;
    	return claim.getPermission(permission, claim.isMember(playerId) ? "members" : "visitors");
    }
    
    /** Whether Inventory#getHolder(boolean) exists here (Paper): the holder without a copy of the block. */
    private static final boolean HOLDER_WITHOUT_SNAPSHOT = hasMethod(Inventory.class, "getHolder", boolean.class);
    
    /** The holder of an inventory, without copying a block's contents where the server allows it. */
    private static InventoryHolder holderOf(Inventory inventory) {
    	return HOLDER_WITHOUT_SNAPSHOT ? inventory.getHolder(false) : inventory.getHolder();
    }

    /**
     * Checks if the block needs to be blocked.
     * 
     * @param block The block.
     * @return True if need block, false otherwise.
     */
    /**
     * Checks if an entity is a hostile mob.
     * Includes all hostile mobs that don't implement the Monster interface
     * (Ghast, MagmaCube, Slime, Hoglin, Zombified Piglin, Phantom, Shulker).
     *
     * @param entity The entity to check.
     * @return true if the entity is a hostile mob.
     */
    private boolean isHostileMob(Entity entity) {
        return entity instanceof Monster
            || entity instanceof Phantom
            || entity instanceof Ghast
            || entity instanceof Slime
            || entity instanceof Hoglin
            || entity instanceof Shulker
            || entity instanceof PigZombie;
    }

    private boolean hasCrossChunkRedstoneSourceAndNeedBlock(Block block) {
        Chunk currentChunk = SafeChunk.of(block);

        for (BlockFace face : BlockFace.values()) {
            Block neighbor = block.getRelative(face);
            if (neighbor.getBlockPower() > 0 && !SafeChunk.of(neighbor).equals(currentChunk)) {
            	if(instance.getMain().sameClaimOwner(SafeChunk.of(neighbor), currentChunk)) return false;
            	if(!instance.getMain().canPermCheck(currentChunk, "Redstone", "Natural")) {
            		return true;
            	}
            }
        }

        return false;
    }
    
    /**
     * Handles piston movement checks across claim boundaries. Every block counts: the chunk it is taken from (or
     * broken in), and the chunk it lands in when it moves; the answer comes after all of them. Deciding on the first
     * block that left the piston's chunk let a slime block in the wild drag a claim's wall out with it, and a first
     * block landing in the piston owner's own claim approve a push into a neighbour's.
     *
     * @param piston the piston.
     * @param blocks the blocks moved or broken by the piston.
     * @param direction the direction the blocks move in (towards the piston when it retracts).
     * @return true if the piston can move the blocks, false otherwise.
     */
    private boolean canPistonMoveBlocks(Block piston, List<Block> blocks, BlockFace direction) {
    	if (blocks.isEmpty()) return true;
    	String worldName = piston.getWorld().getName();
    	WorldMode mode = instance.getSettings().getWorldMode(worldName);
    	int pistonX = piston.getX() >> 4;
    	int pistonZ = piston.getZ() >> 4;
    	Claim pistonClaim = null;
    	boolean pistonClaimRead = false;
    	// One answer per chunk: a piston usually moves several blocks of the same one.
    	Set<Long> checked = new HashSet<>();
    	for (Block block : blocks) {
    		Block[] reached = block.getPistonMoveReaction() == PistonMoveReaction.BREAK
    				? new Block[] { block }
    				: new Block[] { block, block.getRelative(direction) };
    		for (Block b : reached) {
    			int x = b.getX() >> 4;
    			int z = b.getZ() >> 4;
    			if (x == pistonX && z == pistonZ) continue;
    			if (!checked.add(((long) x << 32) ^ (z & 0xffffffffL))) continue;
    			Claim claim = instance.getMain().getClaim(worldName, x, z);
    			if (claim == null) {
    				if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("Redstone")) return false;
    				continue;
    			}
    			if (!pistonClaimRead) {
    				pistonClaim = instance.getMain().getClaim(worldName, pistonX, pistonZ);
    				pistonClaimRead = true;
    			}
    			// The same owner's land on both sides
    			if (pistonClaim != null && pistonClaim.getUUID().equals(claim.getUUID())) continue;
    			if (!claim.getPermission("Redstone", "Natural")) return false;
    		}
    	}
    	return true;
    }
    
    /**
     * Handles weather settings for the player.
     *
     * @param player The player.
     * @param chunk  The chunk.
     */
    private void handleWeatherSettings(Player player, Chunk to, Chunk from) {
    	Claim claimTo = instance.getMain().getClaim(to);
    	Claim claimFrom = instance.getMain().getClaim(from);
        if (instance.getMain().checkIfClaimExists(to) && !claimTo.getPermissionForPlayer("Weather",player)) {
            player.setPlayerWeather(WeatherType.CLEAR);
        } else if (instance.getMain().checkIfClaimExists(from) && !claimFrom.getPermissionForPlayer("Weather",player)) {
            player.resetPlayerWeather();
        }
    }
    
    /**
     * Handles auto fly functionality for the player.
     *
     * @param player  The player.
     * @param cPlayer The custom player object.
     * @param chunk   The chunk.
     * @param owner   The owner of the chunk.
     */
    private void handleAutoFly(Player player, CPlayer cPlayer, Chunk chunk, String owner) {
    	Claim claim = instance.getMain().getClaim(chunk);
        if (cPlayer.getClaimAutofly() && ((claim != null && claim.getUUID().equals(player.getUniqueId())) || claim != null && claim.getPermissionForPlayer("Fly", player)) && !instance.isFolia()) {
            instance.getPlayerMain().activePlayerFly(player);
            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-enabled"), "CHAT");
            }
        } else if (claim != null && !claim.getPermissionForPlayer("Fly", player) && !(claim != null && claim.getUUID().equals(player.getUniqueId())) && cPlayer.getClaimFly() && !instance.isFolia()) {
            instance.getPlayerMain().removePlayerFly(player);
            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-disabled"), "CHAT");
            }
        }
    }
    
    /**
     * Handles auto del chunk functionality.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk.
     * @param world The world name.
     */
    private void handleAutoDelChunk(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        if (instance.getSettings().getWorldMode(world) == WorldMode.DISABLED) {
            player.sendMessage(instance.getLanguage().getMessage("autodelchunk-world-disabled").replace("%world%", world));
            cPlayer.setClaimAuto("");
        } else {
        	Claim claim = cPlayer.getTargetClaimChunk();
        	if(claim == null) return;
            if(claim.getChunks().size() == 1) {
            	player.sendMessage(instance.getLanguage().getMessage("cannot-remove-only-remaining-chunk"));
            	return;
            }
			Set<Chunk> chunks = new HashSet<>(claim.getChunks());
			if(!chunks.contains(chunk)) {
				player.sendMessage(instance.getLanguage().getMessage("chunk-not-in-claim"));
				return;
			}
			chunks.remove(chunk);
            if(!instance.getMain().isAnyChunkAdjacent(chunks, chunk)) {
            	player.sendMessage(instance.getLanguage().getMessage("one-chunk-must-be-adjacent-delchunk"));
            	return;
            }
            instance.getMain().removeClaimChunk(claim, chunk)
	        	.thenAccept(success -> {
	        		if (success) {
	        			String chunk_string = world+";"+String.valueOf(chunk.getX())+";"+String.valueOf(chunk.getZ());
	        			instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("delete-chunk-success").replace("%chunk%", "["+chunk_string+"]").replace("%claim-name%", claim.getName())));
	        		} else {
	        			instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error-delete-chunk")));
	        		}
	        	})
	            .exceptionally(ex -> {
	                instance.getLogger().severe("Async claim event operation failed: " + ex.getMessage());
	                ex.printStackTrace();
	                return null;
	            });
        }
    }
    
    /**
     * Handles auto add chunk functionality.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk.
     * @param world The world name.
     */
    private void handleAutoAddChunk(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        // One copy for every server type (ClaimMain): payment, WorldGuard flag and checks as for /claim addchunk.
        instance.getMain().autoAddChunk(player, cPlayer, chunk, world);
    }
    
    /**
     * Handles auto unclaim functionality.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk.
     * @param world The world name.
     */
    private void handleAutoUnclaim(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        if (instance.getSettings().getWorldMode(world) == WorldMode.DISABLED) {
            player.sendMessage(instance.getLanguage().getMessage("autounclaim-world-disabled").replace("%world%", world));
            cPlayer.setClaimAuto("");
        } else {
        	
        	if (!instance.getMain().checkIfClaimExists(chunk)) {
            	player.sendMessage(instance.getLanguage().getMessage("free-territory"));
                return;
            }
            
            Claim claim = instance.getMain().getClaim(chunk);
            String owner = claim.getOwner();
            
            if (owner.equals("*") && player.hasPermission("scs.admin")) {
            	instance.getMain().deleteClaim(claim)
            		.thenAccept(success -> {
            			if (success) {
            				player.sendMessage(instance.getLanguage().getMessage("delete-claim-protected-area"));
            			} else {
            				player.sendMessage(instance.getLanguage().getMessage("error"));
            			}
            		})
                    .exceptionally(ex -> {
                        instance.getLogger().severe("Async claim event operation failed: " + ex.getMessage());
                        ex.printStackTrace();
                        return null;
                    });
            	return;
            }
            
            if (!claim.getUUID().equals(player.getUniqueId())) {
            	player.sendMessage(instance.getLanguage().getMessage("territory-not-yours"));
                return;
            }
            
            instance.getMain().deleteClaim(claim)
            	.thenAccept(success -> {
            		if (success) {
            			player.sendMessage(instance.getLanguage().getMessage("territory-delete-success"));
            		} else {
            			player.sendMessage(instance.getLanguage().getMessage("error"));
            		}
            	})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async claim event operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
        }
    }
    
    /**
     * Handles auto claim functionality.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk.
     * @param world The world name.
     */
    private void handleAutoClaim(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        // One copy for every server type (ClaimMain): payment, WorldGuard flag and checks as for /claim.
        instance.getMain().autoClaim(player, cPlayer, chunk, world);
    }
    
    /**
     * Handles auto map functionality.
     *
     * @param player The player.
     * @param cPlayer The custom player object.
     * @param chunk The chunk.
     * @param world The world name.
     */
    private void handleAutoMap(Player player, CPlayer cPlayer, Chunk chunk, String world) {
        if (instance.getSettings().getWorldMode(world) == WorldMode.DISABLED) {
            player.sendMessage(instance.getLanguage().getMessage("automap-world-disabled").replace("%world%", world));
            cPlayer.setClaimAutomap(false);
        } else {
            instance.getMain().getMap(player, chunk, true);
        }
    }
    
    /**
     * Handles enter and leave messages.
     *
     * @param player The player.
     * @param to The chunk the player is moving to.
     * @param from The chunk the player is moving from.
     * @param ownerTO The owner of the chunk the player is moving to.
     * @param ownerFROM The owner of the chunk the player is moving from.
     */
    private void handleEnterLeaveMessages(Player player, Chunk to, Chunk from, String ownerTO, String ownerFROM) {
        if (instance.getSettings().getBooleanSetting("enter-leave-messages")) {
            enterleaveMessages(player, to, from, ownerTO, ownerFROM);
        }
        if (instance.getSettings().getBooleanSetting("enter-leave-chat-messages")) {
            enterleaveChatMessages(player, to, from, ownerTO, ownerFROM);
        }
        if (instance.getSettings().getBooleanSetting("enter-leave-title-messages")) {
            enterleavetitleMessages(player, to, from, ownerTO, ownerFROM);
        }
    }

    /**
     * Sends the claim enter message to the player (chat).
     *
     * @param player the player.
     * @param to the chunk the player is entering.
     * @param from the chunk the player is leaving.
     * @param ownerTO the owner of the chunk the player is entering.
     * @param ownerFROM the owner of the chunk the player is leaving.
     */
    private void enterleaveChatMessages(Player player, Chunk to, Chunk from, String ownerTO, String ownerFROM) {
        String playerName = player.getName();
        String toName = instance.getMain().getClaimNameByChunk(to);
        String fromName = instance.getMain().getClaimNameByChunk(from);

        if (instance.getMain().checkIfClaimExists(to)) {
        	Claim claim = instance.getMain().getClaim(to);
        	String message;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.chat")) {
                message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area-for-sale-chat")
                        		.replace("%name%", toName)
                        		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                        		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
                        : instance.getLanguage().getMessage("enter-territory-for-sale-chat")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName)
                  		  .replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                  		  .replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
                message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area-chat").replace("%name%", toName)
                        : instance.getLanguage().getMessage("enter-territory-chat")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName);
        	}

            instance.executeEntitySync(player, () -> player.sendMessage(message));
            return;
        }

        if (instance.getMain().checkIfClaimExists(from)) {
            String message = ownerFROM.equals("*")
                    ? instance.getLanguage().getMessage("leave-protected-area").replace("%name%", fromName)
                    : instance.getLanguage().getMessage("leave-territory")
                      .replace("%owner%", ownerFROM)
                      .replace("%player%", playerName)
                      .replace("%name%", fromName);
            instance.executeEntitySync(player, () -> player.sendMessage(message));
        }
    }


    /**
     * Sends the claim enter message to the player (action bar).
     *
     * @param player the player.
     * @param to the chunk the player is entering.
     * @param from the chunk the player is leaving.
     * @param ownerTO the owner of the chunk the player is entering.
     * @param ownerFROM the owner of the chunk the player is leaving.
     */
    private void enterleaveMessages(Player player, Chunk to, Chunk from, String ownerTO, String ownerFROM) {
        String playerName = player.getName();
        String toName = instance.getMain().getClaimNameByChunk(to);
        String fromName = instance.getMain().getClaimNameByChunk(from);

        if (instance.getMain().checkIfClaimExists(to)) {
        	Claim claim = instance.getMain().getClaim(to);
        	String message;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.actionbar")) {
        		message = ownerTO.equals("*")
                    ? instance.getLanguage().getMessage("enter-protected-area-for-sale")
                    		.replace("%name%", toName)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                    		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
                    : instance.getLanguage().getMessage("enter-territory-for-sale")
                      .replace("%owner%", ownerTO)
                      .replace("%player%", playerName)
                      .replace("%name%", toName)
              		  .replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
              		  .replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
        		message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area").replace("%name%", toName)
                        : instance.getLanguage().getMessage("enter-territory")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName);
        	}
            instance.executeEntitySync(player, () -> instance.getMain().sendMessage(player, message, "ACTION_BAR"));
            return;
        }

        if (instance.getMain().checkIfClaimExists(from)) {
            String message = ownerFROM.equals("*")
                    ? instance.getLanguage().getMessage("leave-protected-area").replace("%name%", fromName)
                    : instance.getLanguage().getMessage("leave-territory")
                      .replace("%owner%", ownerFROM)
                      .replace("%player%", playerName)
                      .replace("%name%", fromName);
            instance.executeEntitySync(player, () -> instance.getMain().sendMessage(player, message, "ACTION_BAR"));
        }
    }

    /**
     * Sends the claim enter message to the player (title).
     *
     * @param player the player.
     * @param to the chunk the player is entering.
     * @param from the chunk the player is leaving.
     * @param ownerTO the owner of the chunk the player is entering.
     * @param ownerFROM the owner of the chunk the player is leaving.
     */
    private void enterleavetitleMessages(Player player, Chunk to, Chunk from, String ownerTO, String ownerFROM) {
        String toName = instance.getMain().getClaimNameByChunk(to);
        String fromName = instance.getMain().getClaimNameByChunk(from);
        String playerName = player.getName();
        
        if (instance.getMain().checkIfClaimExists(to)) {
        	Claim claim = instance.getMain().getClaim(to);
        	String toTitleKey;
        	String toSubtitleKey;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.title")) {
            	toTitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-for-sale-title")
            	        .replace("%name%", toName)
            	        .replace("%owner%", ownerTO)
            	        .replace("%player%", playerName)
                		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                  		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
            			: instance.getLanguage().getMessage("enter-territory-for-sale-title")
                	        .replace("%name%", toName)
                	        .replace("%owner%", ownerTO)
                	        .replace("%player%", playerName)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                      		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
            	toSubtitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-for-sale-subtitle")
            	        .replace("%name%", toName)
            	        .replace("%owner%", ownerTO)
            	        .replace("%player%", playerName)
                		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                  		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
            	        : instance.getLanguage().getMessage("enter-territory-for-sale-subtitle")
                	        .replace("%name%", toName)
                	        .replace("%owner%", ownerTO)
                	        .replace("%player%", playerName)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                      		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
            	toTitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-title")
            	        .replace("%name%", toName)
            	        .replace("%owner%", ownerTO)
            	        .replace("%player%", playerName)
            			: instance.getLanguage().getMessage("enter-territory-title")
                	        .replace("%name%", toName)
                	        .replace("%owner%", ownerTO)
                	        .replace("%player%", playerName);;
            	toSubtitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-subtitle")
            	        .replace("%name%", toName)
            	        .replace("%owner%", ownerTO)
            	        .replace("%player%", playerName)
            	        : instance.getLanguage().getMessage("enter-territory-subtitle")
                	        .replace("%name%", toName)
                	        .replace("%owner%", ownerTO)
                	        .replace("%player%", playerName);
        	}

        	instance.executeEntitySync(player, () -> player.sendTitle(toTitleKey, toSubtitleKey, 5, 25, 5));
            return;
        }
        
        if (instance.getMain().checkIfClaimExists(from)) {
        	String fromTitleKey = ownerFROM.equals("*") ? "leave-protected-area-title" : "leave-territory-title";
        	String fromSubtitleKey = ownerFROM.equals("*") ? "leave-protected-area-subtitle" : "leave-territory-subtitle";

        	String title = instance.getLanguage().getMessage(fromTitleKey)
        	        .replace("%name%", fromName)
        	        .replace("%owner%", ownerFROM)
        	        .replace("%player%", playerName);
        	String subtitle = instance.getLanguage().getMessage(fromSubtitleKey)
        	        .replace("%name%", fromName)
        	        .replace("%owner%", ownerFROM)
        	        .replace("%player%", playerName);
        	instance.executeEntitySync(player, () -> player.sendTitle(title, subtitle, 5, 25, 5));
        }
    }
    
    /**
     * Cancels the teleport event and sends a message to the player.
     *
     * @param event   The player teleport event.
     * @param player  The player.
     * @param message The message key to send.
     */
    private void cancelTeleport(ProjectileHitEvent event, Player player, String message) {
    	event.getEntity().remove();
    	event.setCancelled(true);
        instance.getMain().sendMessage(player, instance.getLanguage().getMessage(message), instance.getSettings().getSetting("protection-message"));
    }
    
}
