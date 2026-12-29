package fr.xyness.SCS.Listeners;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.WeatherType;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.util.Vector;

import fr.xyness.SCS.ClaimMain;
import fr.xyness.SCS.SimpleClaimSystem;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Types.CustomSet;
import fr.xyness.SCS.Types.SafeChunk;
import fr.xyness.SCS.Types.WorldMode;

/**
 * This class handles events related to players entering and leaving claims.
 * It implements the Listener interface to handle various player events.
 */
public class ClaimEventsEnterLeave implements Listener {

    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;


    /**
     * Constructor for ClaimEventsEnterLeave.
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public ClaimEventsEnterLeave(SimpleClaimSystem instance) {
    	this.instance = instance;
    }

    /**
     * Handles the player join event. Registers the player, updates the player's BossBar, 
     * and sends an update message if the player has admin permissions.
     *
     * @param event the player join event.
     */
    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        instance.getPlayerMain().addPlayerPermSetting(player);
        instance.getPlayerMain().checkPlayer(player);
        if (player.hasPermission("scs.admin")) {
        	// The claims that could not be read: said to the admins, not only in the console
        	if (instance.getMain().isClaimsLocked()) {
        		player.sendMessage(instance.getLanguage().getMessage("claims-locked-admin"));
        	} else if (instance.getMain().getUnreadableClaimsCount() > 0) {
        		player.sendMessage(instance.getLanguage().getMessage("claims-unreadable-admin").replace("%count%", String.valueOf(instance.getMain().getUnreadableClaimsCount())));
        	}
        }
        if (player.hasPermission("scs.admin") && instance.getSettings().getBooleanSetting("check-for-updates")
        		&& instance.getSettings().getBooleanSetting("updates-notifications")) {
        	instance.checkForUpdatesAsync().thenAccept(update -> {
        		if(instance.isUpdateAvailable()) {
        			instance.executeEntitySync(player, () -> player.sendMessage(instance.getUpdateMessage()));
        		}
        	});
        }
        Chunk chunk = player.getLocation().getChunk();
        handleWeatherSettings(player, chunk, chunk);
        
        if (!instance.getMain().checkIfClaimExists(chunk)) return;
        
        instance.executeSyncLater(() -> {
            Claim claim = instance.getMain().getClaim(chunk);
            if (instance.getMain().checkBan(claim, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {
            	instance.executeAsyncLater(() -> instance.getMain().teleportPlayerToExpulsion(player), 250);
                return;
            }
            
            if (!claim.getPermissionForPlayer("Enter",player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {
            	instance.executeAsyncLater(() -> instance.getMain().teleportPlayerToExpulsion(player), 250);
                return;
            }
            
            instance.getBossBars().activeBossBar(player,chunk);
        }, 100);

    }

    /**
     * Handles the player quit event. Clears the player's data and removes their BossBar.
     *
     * @param event the player quit event.
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        player.resetPlayerWeather();
        instance.getPlayerMain().removeCPlayer(player.getUniqueId());
        instance.getMain().clearDataForPlayer(player);
        instance.getBossBars().removePlayer(player);
        // What waited for this player: invitations, confirmations
        fr.xyness.SCS.Commands.ClaimCommand.forgetInvitations(player);
        fr.xyness.SCS.Commands.ClaimCommand.isOnCreate.remove(player);
        fr.xyness.SCS.Commands.ClaimCommand.isOnAdd.remove(player);
        fr.xyness.SCS.Commands.UnclaimCommand.isOnDelete.remove(player);
    }
    
    /**
     * Handles the Vehicle Move Events.
     * 
     * @param event The VehicleMoveEvent triggered when a vehicle moves.
     */
    @EventHandler
    public void onVehicleMove(VehicleMoveEvent event) {
    	if (!hasChangedChunk(event)) return;
    	Vehicle vehicle = event.getVehicle();
    	if(vehicle == null) return;
        if (vehicle instanceof Boat || vehicle instanceof Minecart) {
        	if(vehicle.getPassengers().isEmpty()) {
                Chunk to = event.getTo().getChunk();
                Claim claim = instance.getMain().getClaim(to);
                Chunk from = event.getFrom().getChunk();
                Claim claimFrom = instance.getMain().getClaim(from);
                if(claim != null) {
                	if(claimFrom != null && claim.getOwner().equals(claimFrom.getOwner())) {
                		return;
                	}
        	        if (!instance.getMain().canPermCheck(to, "Enter", "Visitors")) {
        	        	Vector velocity = vehicle.getVelocity();
        	        	vehicle.setVelocity(velocity.multiply(-1));
        	        	return;
        	        }
                }
                return;
        	}
        	vehicle.getPassengers().forEach(passenger -> {
                if (passenger instanceof Player) {
                    Player player = (Player) passenger;
                    Chunk to = event.getTo().getChunk();
                    Chunk from = event.getFrom().getChunk();
                    UUID playerId = player.getUniqueId();
                    String playerName = player.getName();
                    CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);
                    if(cPlayer == null) return;
                    String ownerTO = instance.getMain().getOwnerInClaim(to);
                    String ownerFROM = instance.getMain().getOwnerInClaim(from);

                    Claim claim = instance.getMain().getClaim(to);
                    if(claim != null) {
            	        if (instance.getMain().checkBan(claim, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {
            	            Vector direction = player.getLocation().getDirection();
            	            direction.multiply(-1);
            	            Location newLocation = player.getLocation().add(direction.normalize().multiply(3));
            	            instance.getMain().teleportPlayer(player, newLocation);
            	        	vehicle.remove();
            	            instance.getMain().sendMessage(player, instance.getLanguage().getMessage("player-banned"), instance.getSettings().getSetting("protection-message"));
            	        	if(instance.getSettings().getBooleanSetting("claim-particles-not-enter")) {
            	        		instance.getMain().displayChunksNotEnter(player, new CustomSet<>(claim.getChunks()));
            	        	}
            	            return;
            	        }
            	        if (!claim.getPermissionForPlayer("Enter",player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {
            	            Vector direction = player.getLocation().getDirection();
            	            direction.multiply(-1);
            	            Location newLocation = player.getLocation().add(direction.normalize().multiply(3));
            	            instance.getMain().teleportPlayer(player, newLocation);
            	        	vehicle.remove();
            	        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("enter"), instance.getSettings().getSetting("protection-message"));
            	        	if(instance.getSettings().getBooleanSetting("claim-particles-not-enter")) {
            	        		instance.getMain().displayChunksNotEnter(player, new CustomSet<>(claim.getChunks()));
            	        	}
            	        	return;
            	        }
            	        
            	        if (cPlayer.getClaimAutofly() && (ownerTO.equals(playerName) || claim.getPermissionForPlayer("Fly",player)) && !instance.isFolia()) {
            	            instance.getPlayerMain().activePlayerFly(player);
            	            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
            	                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-enabled"), "CHAT");
            	            }
            	        } else if (!claim.getPermissionForPlayer("Fly",player) && !ownerTO.equals(playerName) && cPlayer.getClaimFly() && !instance.isFolia()) {
            	            instance.getPlayerMain().removePlayerFly(player);
            	            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
            	                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-disabled"), "CHAT");
            	            }
            	        }
                    } else {
                    	instance.getPlayerMain().removePlayerFly(player);
                    }

                    handleWeatherSettings(player,to,from);

                    instance.getBossBars().activeBossBar(player, to);

                    String world = player.getWorld().getName();
                    
                    if (!ownerTO.equals(ownerFROM)) {
                        handleEnterLeaveMessages(player, to, from, ownerTO, ownerFROM);
                    }
                    
                    if (cPlayer.getClaimAuto().equals("addchunk")) {
                        handleAutoAddChunk(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("delchunk")) {
                        handleAutoDelChunk(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("claim")) {
                        handleAutoClaim(player, cPlayer, to, world);
                    } else if (cPlayer.getClaimAuto().equals("unclaim")) {
                        handleAutoUnclaim(player, cPlayer, to, world);
                    }

                    if (cPlayer.getClaimAutomap()) {
                        handleAutoMap(player, cPlayer, to, world);
                    }
                }
            });
        }
    }

    /**
     * Handles the player move event. Updates the player's BossBar and sends enabled messages on changing chunk.
     *
     * @param event the player move event.
     */
    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
    	
    	// Turning the head or moving within a block changes nothing a claim decides: most move packets end here.
    	Location toLoc = event.getTo();
    	Location fromLoc = event.getFrom();
    	if (toLoc == null || (toLoc.getBlockX() == fromLoc.getBlockX() && toLoc.getBlockY() == fromLoc.getBlockY()
    			&& toLoc.getBlockZ() == fromLoc.getBlockZ() && toLoc.getWorld() == fromLoc.getWorld())) return;
    	
    	// By coordinates: no chunk is fetched to look a claim up.
    	Claim claim = instance.getMain().getClaim(SafeChunk.of(toLoc));
    	Player player = event.getPlayer();
        if(claim != null) {
	        if (instance.getMain().checkBan(claim, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {
	        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("player-banned"), instance.getSettings().getSetting("protection-message"));
	        	event.setCancelled(true);
	        	instance.getMain().teleportPlayerToExpulsion(player);
	        	return;
	        }
	        if (!claim.getPermissionForPlayer("Enter",player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {
	        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("enter"), instance.getSettings().getSetting("protection-message"));
	        	event.setCancelled(true);
	        	instance.getMain().teleportPlayerToExpulsion(player);
	        	return;
	        }
	        // Stop elytra gliding into claims where Elytra is disabled
	        if (player.isGliding() && !claim.getPermissionForPlayer("Elytra", player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) {
	        	player.setGliding(false);
	        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("elytra"), instance.getSettings().getSetting("protection-message"));
	        }
        }

        if (!hasChangedChunk(event)) return;

        // The real chunk (without fetching it): the arrival effects, auto-claim among them, keep it.
        Chunk to = ClaimMain.chunkAt(toLoc);
        Chunk from = ClaimMain.chunkAt(fromLoc);
        
        UUID playerId = player.getUniqueId();
        String playerName = player.getName();
        CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);
        if(cPlayer == null) return;
        String ownerTO = instance.getMain().getOwnerInClaim(to);
        String ownerFROM = instance.getMain().getOwnerInClaim(from);

        if(claim != null) {
	        if (instance.getMain().checkBan(claim, player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.ban")) {

	        	Location playerLocation = player.getLocation();
	        	double deltaX = toLoc.getX() - fromLoc.getX();
	        	double deltaZ = toLoc.getZ() - fromLoc.getZ();
	        	if (deltaX > 0) {
	        	    playerLocation.setX(playerLocation.getX() - 3);
	        	} else if (deltaX < 0) {
	        	    playerLocation.setX(playerLocation.getX() + 3);
	        	}

	        	if (deltaZ > 0) {
	        	    playerLocation.setZ(playerLocation.getZ() - 3);
	        	} else if (deltaZ < 0) {
	        	    playerLocation.setZ(playerLocation.getZ() + 3);
	        	}
	        	playerLocation.setY(player.getLocation().getY());
	        	
	            instance.getMain().teleportPlayer(player, playerLocation);
	            instance.getMain().sendMessage(player, instance.getLanguage().getMessage("player-banned"), instance.getSettings().getSetting("protection-message"));
	        	if(instance.getSettings().getBooleanSetting("claim-particles-not-enter")) {
	        		instance.getMain().displayChunksNotEnter(player, new CustomSet<>(claim.getChunks()));
	        	}
	            return;
	        }
	        if (!claim.getPermissionForPlayer("Enter",player) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.enter")) {

	        	Location playerLocation = player.getLocation();
	        	double deltaX = toLoc.getX() - fromLoc.getX();
	        	double deltaZ = toLoc.getZ() - fromLoc.getZ();
	        	if (deltaX > 0) {
	        	    playerLocation.setX(playerLocation.getX() - 3);
	        	} else if (deltaX < 0) {
	        	    playerLocation.setX(playerLocation.getX() + 3);
	        	}

	        	if (deltaZ > 0) {
	        	    playerLocation.setZ(playerLocation.getZ() - 3);
	        	} else if (deltaZ < 0) {
	        	    playerLocation.setZ(playerLocation.getZ() + 3);
	        	}
	        	playerLocation.setY(player.getLocation().getY());
	        	
	            instance.getMain().teleportPlayer(player, playerLocation);
	        	instance.getMain().sendMessage(player, instance.getLanguage().getMessage("enter"), instance.getSettings().getSetting("protection-message"));
	        	if(instance.getSettings().getBooleanSetting("claim-particles-not-enter")) {
	        		instance.getMain().displayChunksNotEnter(player, new CustomSet<>(claim.getChunks()));
	        	}
	        	return;
	        }
	        
	        if (cPlayer.getClaimAutofly() && (ownerTO.equals(playerName) || claim.getPermissionForPlayer("Fly",player)) && !instance.isFolia()) {
	            instance.getPlayerMain().activePlayerFly(player);
	            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
	                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-enabled"), "CHAT");
	            }
	        } else if (!claim.getPermissionForPlayer("Fly",player) && !ownerTO.equals(playerName) && cPlayer.getClaimFly() && !instance.isFolia()) {
	            instance.getPlayerMain().removePlayerFly(player);
	            if (instance.getSettings().getBooleanSetting("claim-fly-message-auto-fly")) {
	                instance.getMain().sendMessage(player, instance.getLanguage().getMessage("fly-disabled"), "CHAT");
	            }
	        }
        } else {
        	instance.getPlayerMain().removePlayerFly(player);
        }

        handleWeatherSettings(player,to,from);

        instance.getBossBars().activeBossBar(player, to);

        String world = player.getWorld().getName();
        
        if (!ownerTO.equals(ownerFROM)) {
            handleEnterLeaveMessages(player, to, from, ownerTO, ownerFROM);
        }
        
        if (cPlayer.getClaimAuto().equals("addchunk")) {
            handleAutoAddChunk(player, cPlayer, to, world);
        } else if (cPlayer.getClaimAuto().equals("delchunk")) {
            handleAutoDelChunk(player, cPlayer, to, world);
        } else if (cPlayer.getClaimAuto().equals("claim")) {
            handleAutoClaim(player, cPlayer, to, world);
        } else if (cPlayer.getClaimAuto().equals("unclaim")) {
            handleAutoUnclaim(player, cPlayer, to, world);
        }

        if (cPlayer.getClaimAutomap()) {
            handleAutoMap(player, cPlayer, to, world);
        }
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
        	String desc = claim.getDescription();
        	String message;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.chat")) {
                message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area-for-sale-chat")
                        		.replace("%name%", toName)
                        		.replace("%description%", desc)
                        		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                        		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
                        : instance.getLanguage().getMessage("enter-territory-for-sale-chat")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName)
                          .replace("%description%", desc)
                  		  .replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                  		  .replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
                message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area-chat")
                          .replace("%name%", toName)
                          .replace("%description%", desc)
                        : instance.getLanguage().getMessage("enter-territory-chat")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName)
                          .replace("%description%", desc);
        	}

            instance.executeEntitySync(player, () -> player.sendMessage(message));
            return;
        }

        if (instance.getMain().checkIfClaimExists(from)) {
        	Claim fromClaim = instance.getMain().getClaim(from);
        	String fromDesc = fromClaim != null ? fromClaim.getDescription() : "";
            String message = ownerFROM.equals("*")
                    ? instance.getLanguage().getMessage("leave-protected-area-chat")
                      .replace("%name%", fromName)
                      .replace("%description%", fromDesc)
                    : instance.getLanguage().getMessage("leave-territory-chat")
                      .replace("%owner%", ownerFROM)
                      .replace("%player%", playerName)
                      .replace("%name%", fromName)
                      .replace("%description%", fromDesc);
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
        	String desc = claim.getDescription();
        	String message;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.actionbar")) {
        		message = ownerTO.equals("*")
                    ? instance.getLanguage().getMessage("enter-protected-area-for-sale")
                    		.replace("%name%", toName)
                    		.replace("%description%", desc)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
                    		.replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
                    : instance.getLanguage().getMessage("enter-territory-for-sale")
                      .replace("%owner%", ownerTO)
                      .replace("%player%", playerName)
                      .replace("%name%", toName)
                      .replace("%description%", desc)
              		  .replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice())))
              		  .replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
        		message = ownerTO.equals("*")
                        ? instance.getLanguage().getMessage("enter-protected-area")
                          .replace("%name%", toName)
                          .replace("%description%", desc)
                        : instance.getLanguage().getMessage("enter-territory")
                          .replace("%owner%", ownerTO)
                          .replace("%player%", playerName)
                          .replace("%name%", toName)
                          .replace("%description%", desc);
        	}
            instance.executeEntitySync(player, () -> instance.getMain().sendMessage(player, message, "ACTION_BAR"));
            return;
        }

        if (instance.getMain().checkIfClaimExists(from)) {
        	Claim fromClaim = instance.getMain().getClaim(from);
        	String fromDesc = fromClaim != null ? fromClaim.getDescription() : "";
            String message = ownerFROM.equals("*")
                    ? instance.getLanguage().getMessage("leave-protected-area")
                      .replace("%name%", fromName)
                      .replace("%description%", fromDesc)
                    : instance.getLanguage().getMessage("leave-territory")
                      .replace("%owner%", ownerFROM)
                      .replace("%player%", playerName)
                      .replace("%name%", fromName)
                      .replace("%description%", fromDesc);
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
        	String desc = claim.getDescription();
        	String toTitleKey;
        	String toSubtitleKey;
        	if(claim.getSale() && instance.getSettings().getBooleanSetting("announce-sale.title")) {
            	toTitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-for-sale-title")
            	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
                		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice()))).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
            			: instance.getLanguage().getMessage("enter-territory-for-sale-title")
                	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice()))).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
            	toSubtitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-for-sale-subtitle")
            	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
                		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice()))).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"))
            	        : instance.getLanguage().getMessage("enter-territory-for-sale-subtitle")
                	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
                    		.replace("%price%", instance.getMain().getPrice(String.valueOf(claim.getPrice()))).replace("%money-symbol%", instance.getLanguage().getMessage("money-symbol"));
        	} else {
            	toTitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-title")
            	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
            			: instance.getLanguage().getMessage("enter-territory-title")
                	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc);
            	toSubtitleKey = ownerTO.equals("*") ? instance.getLanguage().getMessage("enter-protected-area-subtitle")
            	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc)
            	        : instance.getLanguage().getMessage("enter-territory-subtitle")
                	        .replace("%name%", toName).replace("%owner%", ownerTO).replace("%player%", playerName).replace("%description%", desc);
        	}

        	instance.executeEntitySync(player, () -> player.sendTitle(toTitleKey, toSubtitleKey, 5, 25, 5));
            return;
        }

        if (instance.getMain().checkIfClaimExists(from)) {
        	Claim fromClaim = instance.getMain().getClaim(from);
        	String fromDesc = fromClaim != null ? fromClaim.getDescription() : "";
        	String fromTitleKey = ownerFROM.equals("*") ? "leave-protected-area-title" : "leave-territory-title";
        	String fromSubtitleKey = ownerFROM.equals("*") ? "leave-protected-area-subtitle" : "leave-territory-subtitle";

        	String title = instance.getLanguage().getMessage(fromTitleKey)
        	        .replace("%name%", fromName).replace("%owner%", ownerFROM).replace("%player%", playerName).replace("%description%", fromDesc);
        	String subtitle = instance.getLanguage().getMessage(fromSubtitleKey)
        	        .replace("%name%", fromName).replace("%owner%", ownerFROM).replace("%player%", playerName).replace("%description%", fromDesc);
        	instance.executeEntitySync(player, () -> player.sendTitle(title, subtitle, 5, 25, 5));
        }
    }


    /**
     * Checks if the player has changed chunk.
     *
     * @param event the player move event.
     * @return true if the player has changed chunk, false otherwise.
     */
    private boolean hasChangedChunk(PlayerMoveEvent event) {
        int fromChunkX = (event.getFrom().getBlockX() >> 4);
        int fromChunkZ = (event.getFrom().getBlockZ() >> 4);
        int toChunkX = (event.getTo().getBlockX() >> 4);
        int toChunkZ = (event.getTo().getBlockZ() >> 4);
        return fromChunkX != toChunkX || fromChunkZ != toChunkZ;
    }
    
    /**
     * Checks if the player has changed chunk.
     *
     * @param event the player move event.
     * @return true if the vehicle has changed chunk, false otherwise.
     */
    private boolean hasChangedChunk(VehicleMoveEvent event) {
        int fromChunkX = (event.getFrom().getBlockX() >> 4);
        int fromChunkZ = (event.getFrom().getBlockZ() >> 4);
        int toChunkX = (event.getTo().getBlockX() >> 4);
        int toChunkZ = (event.getTo().getBlockZ() >> 4);
        return fromChunkX != toChunkX || fromChunkZ != toChunkZ;
    }
}
