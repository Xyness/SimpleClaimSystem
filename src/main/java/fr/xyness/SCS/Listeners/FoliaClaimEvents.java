package fr.xyness.SCS.Listeners;

import fr.xyness.SCS.Types.SafeChunk;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.WeatherType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import fr.xyness.SCS.SimpleClaimSystem;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Types.CustomSet;
import fr.xyness.SCS.Types.WorldMode;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public class FoliaClaimEvents implements Listener {
	
    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;
    
    /**
     * Constructor for ClaimEventsEnterLeave.
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public FoliaClaimEvents(SimpleClaimSystem instance) {
    	this.instance = instance;
    }
    
    /**
     * Handles the player post respawn event.
     * 
     * @param event The PlayerPostRespawnEvent event.
     */
    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
    	if(instance.isFolia()) {
        	Player player = event.getPlayer();
            
        	event.getRespawnLocation().getWorld().getChunkAtAsync(event.getRespawnLocation())
        		.thenAccept(to -> {
                    instance.executeSync(() -> {
                        String ownerTO = instance.getMain().getOwnerInClaim(to);
                        
                        CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
                        if(cPlayer == null) return;
                        
                        String world = player.getWorld().getName();
                        
                        handleWeatherSettings(player, to, null);
                        instance.getBossBars().activeBossBar(player, to);
                        handleAutoFly(player, cPlayer, to, ownerTO);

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
                    });
        		});

    	}
    }
    
    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
		Player player = event.getPlayer();
		Bukkit.getAsyncScheduler().runAtFixedRate(instance, task -> {
			if(player != null && player.isOnline()) {
				if(!player.isDead()) {
					player.getScheduler().execute(instance, () -> {
                        Chunk to = player.getLocation().getChunk();
                        String ownerTO = instance.getMain().getOwnerInClaim(to);
                        CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
                        if(cPlayer == null) { task.cancel(); return; }
                        handleWeatherSettings(player, to, null);
                        instance.getBossBars().activeBossBar(player, to);
                        handleAutoFly(player, cPlayer, to, ownerTO);
					}, null, 0);
					task.cancel();
				}
			} else {
				task.cancel();
			}
		}, 250, 250, TimeUnit.MILLISECONDS);
    }
    
	/**
	 * Handles player chat events for claim chat.
	 * 
	 * @param event AsyncPlayerChatEvent event.
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPlayerChat(AsyncChatEvent event) {
		Player player = event.getPlayer();
		String playerName = player.getName();
		CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
		if(cPlayer == null) return;
		if(cPlayer.getClaimChat()) {
			event.setCancelled(true);
			String msg = instance.getLanguage().getMessage("chat-format").replace("%player%",playerName).replace("%message%", PlainTextComponentSerializer.plainText().serialize(event.originalMessage()));
			player.sendMessage(msg);
			for(String p : instance.getMain().getAllMembersWithPlayerParallel(playerName)) {
				Player target = Bukkit.getPlayerExact(p);
				if(target != null && target.isOnline()) {
					target.sendMessage(msg);
				}
			}
		}
	}
	
    /**
     * Handles player pickup items events to prevent player pickuping in claims.
     * 
     * @param event The PlayerAttemptPickupItemEvent event.
     */
    @EventHandler
    public void onPlayerPickupItem(PlayerAttemptPickupItemEvent event) {
    	Chunk chunk = SafeChunk.of(event.getItem().getLocation());
    	Player player = event.getPlayer();
    	WorldMode mode = instance.getSettings().getWorldMode(player.getWorld().getName());
    	if(instance.getPlayerMain().checkPermPlayer(player, "scs.bypass")) return;
		if(instance.getMain().checkIfClaimExists(chunk)) {
			Claim claim = instance.getMain().getClaim(chunk);
			if(!claim.getPermissionForPlayer("ItemsPickup", player)) {
				event.setCancelled(true);
				instance.getMain().sendMessage(player,instance.getLanguage().getMessage("itemspickup"), instance.getSettings().getSetting("protection-message"));
				return;
			}
		} else if (mode == WorldMode.SURVIVAL_REQUIRING_CLAIMS && !instance.getSettings().getSettingSRC("ItemsPickup")) {
        	event.setCancelled(true);
        	instance.getMain().sendMessage(player,instance.getLanguage().getMessage("itemspickup-mode"), instance.getSettings().getSetting("protection-message"));
        }
    }
    
    /**
     * Handles the player teleport event.
     *
     * @param event The player teleport event.
     */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
    	// A teleport another plugin refused does not happen: no auto-claim, no message at a place never reached.
    	Player teleported = event.getPlayer();
    	if (event.getTo() == null || event.getTo().getWorld() == null) return;
    	if (!teleported.isOnline() || teleported.hasMetadata("NPC")) return;
    	
    	// Decided in the event, by coordinates (the destination may belong to another region): the teleport is refused,
    	// instead of being undone 50 ms after the player arrived.
    	Claim claimTo = instance.getMain().getClaim(SafeChunk.of(event.getTo()));
    	if (claimTo != null) {
	        if (instance.getMain().checkBan(claimTo, teleported) && !instance.getPlayerMain().checkPermPlayer(teleported, "scs.bypass.ban")) {
	        	event.setCancelled(true);
	            instance.getMain().sendMessage(teleported, instance.getLanguage().getMessage("player-banned"), instance.getSettings().getSetting("protection-message"));
	            return;
	        }
	        if (!claimTo.getPermissionForPlayer("Enter",teleported) && !instance.getPlayerMain().checkPermPlayer(teleported, "scs.bypass.enter")) {
	        	event.setCancelled(true);
	            instance.getMain().sendMessage(teleported, instance.getLanguage().getMessage("enter"), instance.getSettings().getSetting("protection-message"));
	            return;
	        }
	        if (isTeleportBlocked(event, teleported, claimTo)) {
	        	event.setCancelled(true);
	            instance.getMain().sendMessage(teleported, instance.getLanguage().getMessage("teleportations"), instance.getSettings().getSetting("protection-message"));
	            return;
	        }
    	}
    	
    	Bukkit.getRegionScheduler().run(instance, event.getTo(), task -> {
    		// On the region that owns the destination: the real chunk, which the arrival effects keep.
    		Chunk to = event.getTo().getChunk();
    		Bukkit.getRegionScheduler().run(instance, event.getFrom(), subtask -> {
    			Chunk from = event.getFrom().getChunk();
    			// On the player's own thread: the boss bar, fly, weather and auto-claim act on the player, which the
    			// global region thread does not own
    			event.getPlayer().getScheduler().run(instance, maintask -> {
    				Player player = event.getPlayer();
                    if(!player.isOnline() || player.hasMetadata("NPC")) return;
                    UUID playerId = player.getUniqueId();
                    CPlayer cPlayer = instance.getPlayerMain().getCPlayer(playerId);

                    if (!instance.getMain().checkIfClaimExists(to)) {
                    	instance.getBossBars().disableBossBar(player);
                    	if (cPlayer != null) {
                    		instance.getPlayerMain().removePlayerFly(player);
                    	}
                    	return;
                    }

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
            	
            	        if (isTeleportBlocked(event, player, claim)) {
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
    			}, null);
                
    		});
            
    	});
    }
    
    
    
    
    /**
     * Cancels the teleport event and sends a message to the player.
     *
     * @param event   The player teleport event.
     * @param player  The player.
     * @param message The message key to send.
     */
    private void cancelTeleport(PlayerTeleportEvent event, Player player, String message) {
    	instance.executeAsyncLater(() -> instance.getMain().teleportPlayer(player, event.getFrom()), 50);
        instance.getMain().sendMessage(player, instance.getLanguage().getMessage(message), instance.getSettings().getSetting("protection-message"));
    }

    /**
     * Checks if the teleport is blocked based on permissions and teleport causes.
     *
     * @param event   The player teleport event.
     * @param player  The player.
     * @param toChunk The destination chunk.
     * @return True if the teleport is blocked, false otherwise.
     */
    private boolean isTeleportBlocked(PlayerTeleportEvent event, Player player, Claim claim) {
        if (!instance.getPlayerMain().checkPermPlayer(player, "scs.bypass") && !claim.getPermissionForPlayer("Teleportations",player)) {
            switch (event.getCause()) {
                case ENDER_PEARL:
                case CHORUS_FRUIT:
                    return true;
                default:
                    return false;
            }
        }
        return false;
    }
    
    /**
     * Handles weather settings for the player.
     *
     * @param player The player.
     * @param chunk  The chunk.
     */
    private void handleWeatherSettings(Player player, Chunk to, Chunk from) {
    	Claim claimTo = to == null ? null : instance.getMain().getClaim(to);
    	Claim claimFrom = from == null ? null : instance.getMain().getClaim(from);
        if (claimTo != null && !claimTo.getPermissionForPlayer("Weather",player)) {
            player.setPlayerWeather(WeatherType.CLEAR);
        } else if (claimFrom != null && !claimFrom.getPermissionForPlayer("Weather",player)) {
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

}
