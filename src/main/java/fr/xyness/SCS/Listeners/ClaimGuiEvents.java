package fr.xyness.SCS.Listeners;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import fr.xyness.SCS.SimpleClaimSystem;
import fr.xyness.SCS.Commands.ClaimCommand;
import fr.xyness.SCS.Commands.UnclaimCommand;
import fr.xyness.SCS.Config.ClaimGuis;
import fr.xyness.SCS.Config.ClaimPurge;
import fr.xyness.SCS.Guis.ChunkConfirmationGui;
import fr.xyness.SCS.Guis.ClaimBansGui;
import fr.xyness.SCS.Guis.ClaimChunksGui;
import fr.xyness.SCS.Guis.ClaimConfirmationGui;
import fr.xyness.SCS.Guis.ClaimMainGui;
import fr.xyness.SCS.Guis.ClaimListGui;
import fr.xyness.SCS.Guis.ClaimMembersGui;
import fr.xyness.SCS.Guis.ClaimSettingsGui;
import fr.xyness.SCS.Guis.ClaimsGui;
import fr.xyness.SCS.Guis.ClaimsOwnerGui;
import fr.xyness.SCS.Guis.UnclaimConfirmationGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimBansGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimChunksGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimMainGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimMembersGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimsGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimsOwnerGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionClaimsProtectedAreasGui;
import fr.xyness.SCS.Guis.AdminGestion.AdminGestionMainGui;
import fr.xyness.SCS.Types.CPlayer;
import fr.xyness.SCS.Types.Claim;
import fr.xyness.SCS.Types.GuiSettings;
import fr.xyness.SCS.Types.GuiSlot;
import fr.xyness.SCS.Utils.SecondClick;

/**
 * Event listener for claim guis events.
 */
public class ClaimGuiEvents implements Listener {
	
	
	
	
    /** Instance of SimpleClaimSystem */
    private SimpleClaimSystem instance;
    
    
    
    
    /** The Unclaim button of the claim menus: it deletes on a second click within 5 seconds, never on one click. */
    private static final SecondClick UNCLAIM_BUTTON = new SecondClick(5000);

    /**
     * A click on a claim menu's Unclaim button. The first click arms it and adds a "click again" line to its lore;
     * a second click within 5 seconds deletes the claim, whatever claim-confirmation says.
     *
     * @param event the click
     * @param player the player who clicked
     * @param claim the claim of the menu
     */
    private void unclaimButton(InventoryClickEvent event, Player player, Claim claim) {
    	if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.unclaim")) return;
    	if (UNCLAIM_BUTTON.click(player.getUniqueId(), claim.getName())) {
    		player.closeInventory();
    		// Confirmed here: the command deletes at once, without the confirmation menu of claim-confirmation
    		UnclaimCommand.isOnDelete.put(player, claim.getName());
    		Bukkit.dispatchCommand(player, "unclaim "+claim.getName());
    		UnclaimCommand.isOnDelete.remove(player);
    		return;
    	}
    	Inventory top = event.getView().getTopInventory();
    	int slot = event.getSlot();
    	ItemStack button = top.getItem(slot);
    	if (button == null) return;
    	ItemStack original = button.clone();
    	ItemMeta meta = button.getItemMeta();
    	if (meta != null) {
    		List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
    		lore.add(instance.getLanguage().getMessage("unclaim-click-again"));
    		meta.setLore(lore);
    		button.setItemMeta(meta);
    		top.setItem(slot, button);
    	}
    	// Back to its usual lore once the window is over, if the same menu is still open
    	Runnable restore = () -> {
    		if (UNCLAIM_BUTTON.isArmed(player.getUniqueId(), claim.getName())) return;
    		if (player.getOpenInventory().getTopInventory() == top && top.getItem(slot) != null) top.setItem(slot, original);
    	};
    	long ticks = UNCLAIM_BUTTON.windowMillis() / 50 + 1;
    	if (instance.isFolia()) {
    		player.getScheduler().runDelayed(instance, t -> restore.run(), null, ticks);
    	} else {
    		Bukkit.getScheduler().runTaskLater(instance, restore, ticks);
    	}
    }

    /**
     * Constructor for ClaimGuiEvents.
     *
     * @param instance The instance of the SimpleClaimSystem plugin.
     */
    public ClaimGuiEvents(SimpleClaimSystem instance) {
    	this.instance = instance;
    }
    
	

	/**
	 * Whether the clicker still owns, by account, the claim a claim menu was opened on. A menu keeps its claim: the
	 * claim may have been sold, given or unclaimed since, and a click must never act on someone else's claim (a seller
	 * who kept the list open could delete the claim the buyer had just paid for). If not, the menu closes.
	 *
	 * @param player the clicker
	 * @param claim the claim of the menu
	 * @return true if the click may go on
	 */
	private boolean ownsOrClose(Player player, Claim claim) {
		if (instance.getMain().isOwnedBy(claim, player.getUniqueId())) return true;
		player.closeInventory();
		player.sendMessage(instance.getLanguage().getMessage("territory-not-yours"));
		return false;
	}

	/**
	 * Handles inventory close events.
	 * 
	 * @param event The InventoryCloseEvent event.
	 */
    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
    	Player player = (Player) event.getPlayer();
    	Inventory inv = event.getInventory();
    	InventoryHolder holder = inv.getHolder();
    	if(holder instanceof ClaimConfirmationGui) {
    		instance.executeAsyncLater(() -> ClaimCommand.isOnCreate.remove(player), 500);
    	} else if (holder instanceof ChunkConfirmationGui) {
    		instance.executeAsyncLater(() -> ClaimCommand.isOnAdd.remove(player), 500);
    	} else if (holder instanceof UnclaimConfirmationGui) {
    		instance.executeAsyncLater(() -> UnclaimCommand.isOnDelete.remove(player), 500);
    	}
    }
    
	/**
	 * Cancels dragging items over the menus: only clicks were cancelled, so an item dragged into a menu stayed in it
	 * and was lost when the menu closed.
	 *
	 * @param event the drag event
	 */
	@EventHandler
	public void onInventoryDrag(InventoryDragEvent event) {
		if (isClaimMenu(event.getInventory().getHolder())) event.setCancelled(true);
	}

	/**
	 * Whether an inventory is one of this plugin's menus.
	 *
	 * @param holder the holder of the inventory
	 * @return true for a menu of SimpleClaimSystem
	 */
	private static boolean isClaimMenu(InventoryHolder holder) {
		return holder instanceof ClaimMainGui || holder instanceof ClaimSettingsGui || holder instanceof ClaimMembersGui
				|| holder instanceof ClaimChunksGui || holder instanceof ClaimBansGui || holder instanceof ClaimListGui
				|| holder instanceof ClaimsGui || holder instanceof ClaimsOwnerGui || holder instanceof ClaimConfirmationGui
				|| holder instanceof UnclaimConfirmationGui || holder instanceof ChunkConfirmationGui
				|| holder instanceof AdminGestionMainGui || holder instanceof AdminGestionClaimsGui
				|| holder instanceof AdminGestionClaimsOwnerGui || holder instanceof AdminGestionClaimGui
				|| holder instanceof AdminGestionClaimMembersGui || holder instanceof AdminGestionClaimBansGui
				|| holder instanceof AdminGestionClaimsProtectedAreasGui || holder instanceof AdminGestionClaimMainGui
				|| holder instanceof AdminGestionClaimChunksGui;
	}

	/**
	 * Handles inventory click events in the claim GUIs.
	 * 
	 * @param event the inventory click event.
	 */
	@EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
    	Player player = (Player) event.getWhoClicked();
        Inventory inv = event.getClickedInventory();
        // The top inventory, as the event gives it: InventoryView is an interface since 1.21, and a call on it built
        // against an older API only works where the server rewrites it.
        Inventory openInventory = event.getInventory();

        if (inv != null) {
        	
        	InventoryHolder holder = event.getInventory().getHolder();
        	CPlayer cPlayer = instance.getPlayerMain().getCPlayer(player.getUniqueId());
        	if (cPlayer == null) return;

        	if (holder instanceof ClaimMainGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimMainGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimSettingsGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimSettingsGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimMembersGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimMembersGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimChunksGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimChunksGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimBansGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimBansGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimListGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimListGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimsGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimsGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimsOwnerGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimsOwnerGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ClaimConfirmationGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleClaimConfirmationGuiClick(event, player, cPlayer);
        	} else if (holder instanceof UnclaimConfirmationGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleUnclaimConfirmationGuiClick(event, player, cPlayer);
        	} else if (holder instanceof ChunkConfirmationGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleChunkConfirmationGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionMainGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionMainGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimsGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimsGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimsOwnerGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimsOwnerGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimMembersGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimMembersGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimBansGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimBansGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimsProtectedAreasGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimsProtectedAreasGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimMainGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimMainGuiClick(event, player, cPlayer);
        	} else if (holder instanceof AdminGestionClaimChunksGui) {
                if (!inv.equals(openInventory)) {
                    event.setCancelled(true);
                    return;
                }
        		handleAdminGestionClaimChunksGuiClick(event, player, cPlayer);
        	}
        }
	}
	
	
	
	
	/**
     * Handles claim confirmation GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimConfirmationGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("claim_confirmation", clickedSlot);
        if(guiSlot != null) {
            if(guiSlot.getKey().startsWith("confirm-")) {
            	player.closeInventory();
            	int radius = ClaimCommand.isOnCreate.get(player);
            	if(radius == 0) {
            		Bukkit.dispatchCommand(player, "claim");
            	} else {
            		Bukkit.dispatchCommand(player, "claim "+String.valueOf(radius));
            	}
            	return;
            }
            if(guiSlot.getKey().startsWith("cancel-")) {
            	player.closeInventory();
            	ClaimCommand.isOnCreate.remove(player);
            	return;
            }
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        return;
    }
    
	/**
     * Handles unclaim confirmation GUI click events.
     * 
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleUnclaimConfirmationGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("unclaim_confirmation", clickedSlot);
        if(guiSlot != null) {
            if(guiSlot.getKey().startsWith("confirm-")) {
            	player.closeInventory();
            	String claimName = UnclaimCommand.isOnDelete.get(player);
            	Bukkit.dispatchCommand(player, "unclaim "+claimName);
            	return;
            }
            if(guiSlot.getKey().startsWith("cancel-")) {
            	player.closeInventory();
            	UnclaimCommand.isOnDelete.remove(player);
            	return;
            }
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        return;
    }
	
	/**
     * Handles chunk confirmation GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleChunkConfirmationGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("chunk_confirmation", clickedSlot);
        if(guiSlot != null) {
            if(guiSlot.getKey().startsWith("confirm-")) {
            	player.closeInventory();
            	String claimName = ClaimCommand.isOnAdd.get(player);
            	Bukkit.dispatchCommand(player, "claim addchunk "+claimName);
            	return;
            }
            if(guiSlot.getKey().startsWith("cancel-")) {
            	player.closeInventory();
            	ClaimCommand.isOnAdd.remove(player);
            	return;
            }
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        return;
    }
    
	/**
     * Handles claim GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimMainGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null || !ownsOrClose(player, claim)) return;
        
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("main", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
        		case "Settings":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.settings")) return;
        			new ClaimSettingsGui(player,claim,instance,"visitors");
        			return;
        		case "Members":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.members")) return;
        			new ClaimMembersGui(player,claim,1,instance);
        			return;
        		case "Bans":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.bans")) return;
        			new ClaimBansGui(player,claim,1,instance);
        			return;
        		case "Chunks":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.chunks")) return;
        			new ClaimChunksGui(player,claim,1,instance);
        			return;
        		case "Teleport":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) return;
                	player.closeInventory();
                	instance.getMain().goClaim(player, claim.getLocation());
        			return;
        		case "List":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.list")) return;
        			new ClaimListGui(player,1,"owner", instance);
        			return;
        		case "Unclaim":
        			unclaimButton(event, player, claim);
        			return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        return;
    }
    
	/**
     * Handles claim GUI click events.
     * 
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimSettingsGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        String role = cPlayer.getFilter();
        if(claim == null || role == null || !ownsOrClose(player, claim)) return;
        
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("settings", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
        		case "Filter":
                	if(role.equals("visitors")) {
                		role = "members";
                	} else if (role.equals("members")) {
                		role = "natural";
                	} else {
                		role = "visitors";
                	}
                    new ClaimSettingsGui(player,claim,instance,role);
                    return;
        		case "Apply":
                	instance.getMain().applyAllSettings(claim)
            		.thenAccept(success -> {
            			if (success) {
            				instance.executeEntitySync(player, () -> {
                				player.closeInventory();
                				player.sendMessage(instance.getLanguage().getMessage("apply-all-settings-success"));
            				});
            			} else {
            				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
            			}
            		})
                    .exceptionally(ex -> {
                        instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                        ex.printStackTrace();
                        return null;
                    });
                	return;
        		case "Main":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.main")) return;
        			new ClaimMainGui(player,claim,instance);
        			return;
        		case "Members":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.members")) return;
        			new ClaimMembersGui(player,claim,1,instance);
        			return;
        		case "Bans":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.bans")) return;
        			new ClaimBansGui(player,claim,1,instance);
        			return;
        		case "Chunks":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.chunks")) return;
        			new ClaimChunksGui(player,claim,1,instance);
        			return;
        		case "Teleport":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) return;
                	player.closeInventory();
                	instance.getMain().goClaim(player, claim.getLocation());
        			return;
        		case "List":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.list")) return;
        			new ClaimListGui(player,1,"owner", instance);
        			return;
        		case "Unclaim":
        			unclaimButton(event, player, claim);
        			return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(instance.getGuis().isAllowedSlot(clickedSlot,role)) {
        	ItemMeta meta = clickedItem.getItemMeta();
            if (meta != null && meta.hasLore()) {
            	String title = meta.getDisplayName();
                List<String> lore = meta.getLore();
                String check = lore.get(lore.size()-1);
                if(check.equals(instance.getLanguage().getMessage("choice-setting-disabled"))) return;
                String action = instance.getGuis().getSlotPerm(clickedSlot,role);
                if(!instance.getPlayerMain().checkPermPlayer(player, "scs.setting."+action) && !instance.getPlayerMain().checkPermPlayer(player, "scs.setting.*")) return;
                if(title.contains(instance.getLanguage().getMessage("status-enabled"))){
                	instance.getMain().updatePerm(claim, action, false, role)
                		.thenAccept(success -> {
                			if (success) {
                            	// The menu's item, changed on the player's thread
                            	instance.executeEntitySync(player, () -> {
	                            	meta.setDisplayName(title.replace(instance.getLanguage().getMessage("status-enabled"), instance.getLanguage().getMessage("status-disabled")));
	                            	lore.remove(lore.size()-1);
	                            	lore.add(instance.getLanguage().getMessage("choice-disabled"));
	                            	meta.setLore(lore);
	                            	clickedItem.setItemMeta(meta);
                            	});
                			} else {
                				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
                			}
                		})
                        .exceptionally(ex -> {
                            instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                            ex.printStackTrace();
                            return null;
                        });
                    return;
                }
                instance.getMain().updatePerm(claim, action, true, role)
                	.thenAccept(success -> {
                		if (success) {
                        	// The menu's item, changed on the player's thread
                        	instance.executeEntitySync(player, () -> {
	                        	meta.setDisplayName(title.replace(instance.getLanguage().getMessage("status-disabled"), instance.getLanguage().getMessage("status-enabled")));
	                        	lore.remove(lore.size()-1);
	                        	lore.add(instance.getLanguage().getMessage("choice-enabled"));
	                        	meta.setLore(lore);
	                        	clickedItem.setItemMeta(meta);
                        	});
                		} else {
                			instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
                		}
                	})
                    .exceptionally(ex -> {
                        instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                        ex.printStackTrace();
                        return null;
                    });
                return;
            }
        }
        return;
    }

    /**
     * Handles claim members GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimMembersGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null || !ownsOrClose(player, claim)) return;
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("members");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("members", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
        		case "Main":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.main")) return;
        			new ClaimMainGui(player,claim,instance);
        			return;
        		case "Settings":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.settings")) return;
        			new ClaimSettingsGui(player,claim,instance,"visitors");
        			return;
        		case "Bans":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.bans")) return;
        			new ClaimBansGui(player,claim,1,instance);
        			return;
        		case "Chunks":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.chunks")) return;
        			new ClaimChunksGui(player,claim,1,instance);
        			return;
        		case "Teleport":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) return;
                	player.closeInventory();
                	instance.getMain().goClaim(player, claim.getLocation());
        			return;
        		case "List":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.list")) return;
        			new ClaimListGui(player,1,"owner", instance);
        			return;
        		case "Unclaim":
        			unclaimButton(event, player, claim);
        			return;
        		case "BackPage":
                	int page = cPlayer.getGuiPage();
                    new ClaimMembersGui(player,claim,page-1,instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                    new ClaimMembersGui(player,claim,page,instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
        	String targetName = cPlayer.getMapString(clickedSlot);
        	String owner_claim = claim.getOwner();
        	String playerName = player.getName();
        	if(targetName.equals(playerName) && !owner_claim.equals("*")) return;
        	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.remove")) return;
        	String message = instance.getLanguage().getMessage("remove-member-success").replace("%player%", targetName).replace("%claim-name%", claim.getName());
        	instance.getMain().removeClaimMember(claim, targetName)
        		.thenAccept(success -> {
        			if (success) {
        	            int page = cPlayer.getGuiPage();
        	        	new ClaimMembersGui(player,claim,page,instance);
        	        	instance.executeEntitySync(player, () -> player.sendMessage(message));
                        Player target = Bukkit.getPlayerExact(targetName);
                        if(target != null && target.isOnline()) {
                        	instance.executeEntitySync(target, () -> target.sendMessage(instance.getLanguage().getMessage("remove-claim-player").replace("%claim-name%", claim.getName()).replace("%owner%", playerName)));
                        }
        			} else {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
        			}
        		})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
            return;
        }
        return;
    }
    
    /**
     * Handles claim chunks GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimChunksGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null || !ownsOrClose(player, claim)) return;
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("chunks");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("chunks", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
        		case "Main":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.main")) return;
        			new ClaimMainGui(player,claim,instance);
        			return;
        		case "Settings":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.settings")) return;
        			new ClaimSettingsGui(player,claim,instance,"visitors");
        			return;
        		case "Bans":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.bans")) return;
        			new ClaimBansGui(player,claim,1,instance);
        			return;
        		case "Members":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.members")) return;
        			new ClaimMembersGui(player,claim,1,instance);
        			return;
        		case "Teleport":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) return;
                	player.closeInventory();
                	instance.getMain().goClaim(player, claim.getLocation());
        			return;
        		case "List":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.list")) return;
        			new ClaimListGui(player,1,"owner", instance);
        			return;
        		case "Unclaim":
        			unclaimButton(event, player, claim);
        			return;
        		case "BackPage":
                	int page = cPlayer.getGuiPage();
                    new ClaimChunksGui(player,claim,page-1,instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                    new ClaimChunksGui(player,claim,page,instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
        	String chunk = cPlayer.getMapString(clickedSlot);
        	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.delchunk")) return;
        	if (claim.getChunks().size() == 1) return;
        	instance.getMain().removeClaimChunk(claim, chunk)
	    		.thenAccept(success -> {
	    			if (success) {
	    				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("delete-chunk-success").replace("%chunk%", "["+chunk+"]").replace("%claim-name%", claim.getName())));
	    	            int page = cPlayer.getGuiPage();
	    	        	new ClaimChunksGui(player,claim,page,instance);
	    			} else {
	    				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
	    			}
	    		})
	            .exceptionally(ex -> {
	                instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
	                ex.printStackTrace();
	                return null;
	            });
            return;
        }
        return;
    }

    /**
     * Handles claim bans GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimBansGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null || !ownsOrClose(player, claim)) return;
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("bans");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("bans", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
        		case "Main":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.main")) return;
        			new ClaimMainGui(player,claim,instance);
        			return;
        		case "Settings":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.settings")) return;
        			new ClaimSettingsGui(player,claim,instance,"visitors");
        			return;
        		case "Members":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.members")) return;
        			new ClaimMembersGui(player,claim,1,instance);
        			return;
        		case "Chunks":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.chunks")) return;
        			new ClaimChunksGui(player,claim,1,instance);
        			return;
        		case "Teleport":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) return;
                	player.closeInventory();
                	instance.getMain().goClaim(player, claim.getLocation());
        			return;
        		case "List":
        			if(!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.list")) return;
        			new ClaimListGui(player,1,"owner", instance);
        			return;
        		case "Unclaim":
        			unclaimButton(event, player, claim);
        			return;
        		case "BackPage":
                	int page = cPlayer.getGuiPage();
                    new ClaimBansGui(player,claim,page-1,instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                    new ClaimBansGui(player,claim,page,instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
        	String targetName = cPlayer.getMapString(clickedSlot);
        	String playerName = player.getName();
        	if(targetName.equals(playerName)) return;
        	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.unban")) return;
        	String message = instance.getLanguage().getMessage("remove-ban-success").replace("%player%", targetName).replace("%claim-name%", claim.getName());
        	instance.getMain().removeClaimBan(claim, targetName)
        		.thenAccept(success -> {
        			if (success) {
        				instance.executeEntitySync(player, () -> player.sendMessage(message));
        	            int page = cPlayer.getGuiPage();
        	        	new ClaimBansGui(player,claim,page,instance);
                        Player target = Bukkit.getPlayerExact(targetName);
        		        if (target != null && target.isOnline()) {
        		        	instance.executeEntitySync(target, () -> target.sendMessage(instance.getLanguage().getMessage("unbanned-claim-player").replace("%owner%", playerName).replace("%claim-name%", claim.getName())));
        		        }
        			} else {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
        			}
        		})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
            return;
        }
        return;
    }

    /**
     * Handles claim list GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimListGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("list");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("list", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
	        	case "Filter":
	            	String filter = cPlayer.getFilter();
	            	if(filter.equals("owner")) {
	            		filter = "not_owner";
	            	} else {
	            		filter = "owner";
	            	}
	                new ClaimListGui(player,1,filter,instance);
	                return;
        		case "BackPage":
                	int page = cPlayer.getGuiPage()-1;
                    new ClaimListGui(player,page,cPlayer.getFilter(),instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                    new ClaimListGui(player,page,cPlayer.getFilter(),instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
            if(event.getClick() == ClickType.LEFT) {
            	if(instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) {
            		Claim claim = cPlayer.getMapClaim(clickedSlot);
            		if(claim == null) return;
            		if(!claim.getPermissionForPlayer("GuiTeleport",player) && !claim.getUUID().equals(player.getUniqueId())) return;
            		player.closeInventory();
		        	instance.getMain().goClaim(player, cPlayer.getMapLoc(clickedSlot));
		        	return;
            	}
            	return;
            }
            if(cPlayer.getFilter().equals("not_owner")) return;
            if(event.getClick() == ClickType.RIGHT) {
            	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim")) return;
            	Claim claim = cPlayer.getMapClaim(clickedSlot);
            	if (claim == null || !ownsOrClose(player, claim)) return;
                new ClaimMainGui(player,claim,instance);
	        	return;
            }
            if(event.getClick() == ClickType.SHIFT_LEFT) {
            	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.unclaim")) return;
            	Claim claim = cPlayer.getMapClaim(clickedSlot);
            	if (claim == null || !ownsOrClose(player, claim)) return;
            	// Never deleted by a single click: the unclaim confirmation menu first, whatever claim-confirmation says
            	UnclaimCommand.isOnDelete.put(player, claim.getName());
            	new UnclaimConfirmationGui(player, instance);
	        	return;
            }
        }
        return;
    }

    /**
     * Handles claims GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimsGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("claims");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("claims", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
	        	case "Filter":
	            	String filter = cPlayer.getFilter();
	            	if(filter.equals("all")) {
	            		filter = "sales";
	            	} else if (filter.equals("sales")) {
	            		filter = "online";
	            	} else if (filter.equals("online")) {
	            		filter = "offline";
	            	} else {
	            		filter = "all";
	            	}
	                new ClaimsGui(player,1,filter,instance);
	                return;
        		case "BackPage":
                	int page = cPlayer.getGuiPage()-1;
                    new ClaimsGui(player,page,cPlayer.getFilter(),instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                    new ClaimsGui(player,page,cPlayer.getFilter(),instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
        	String owner = cPlayer.getMapString(clickedSlot);
        	if(owner == null) return;
        	String filter = cPlayer.getFilter();
        	if(filter.equals("sales")) {
        		new ClaimsOwnerGui(player,1,filter,owner,instance);
        		return;
        	}
        	new ClaimsOwnerGui(player,1,"all",owner,instance);
        	return;
        }
        return;
    }

    /**
     * Handles claims owner GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleClaimsOwnerGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        GuiSettings guiSettings = ClaimGuis.gui_settings.get("claims_owner");
        GuiSlot guiSlot = instance.getGuis().getGuiSlotByClickedSlot("claims_owner", clickedSlot);
        if(guiSlot != null) {
        	String key = guiSlot.getKey();
        	switch(key) {
	        	case "Filter":
	            	String filter = cPlayer.getFilter();
	            	if(filter.equals("all")) {
	            		filter = "sales";
	            	} else {
	            		filter = "all";
	            	}
	                new ClaimsOwnerGui(player,1,filter,cPlayer.getOwner(),instance);
	                return;
	        	case "BackPageOther":
	            	if(cPlayer.getGuiPage() == 1) {
	            		new ClaimsGui(player,1,"all",instance);
	            		return;
	            	}
        		case "BackPage":
	            	if(cPlayer.getGuiPage() == 1) {
	            		new ClaimsGui(player,1,"all",instance);
	            		return;
	            	}
                	int page = cPlayer.getGuiPage()-1;
                    new ClaimsOwnerGui(player,page,cPlayer.getFilter(),cPlayer.getOwner(),instance);
                    return;
        		case "NextPage":
                	page = cPlayer.getGuiPage()+1;
                	new ClaimsOwnerGui(player,page,cPlayer.getFilter(),cPlayer.getOwner(),instance);
                    return;
        	}
            String action = guiSlot.getAction();
            if(action != null && !action.isBlank()) {
            	instance.getGuis().executeAction(player, guiSlot, event.getClick());
            }
        }
        
        if(guiSettings.getSlots().contains(clickedSlot)) {
        	Claim claim = cPlayer.getMapClaim(clickedSlot);
        	if(event.getClick() == ClickType.LEFT) {
        		if(instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.tp")) {
		            if(!claim.getPermissionForPlayer("GuiTeleport",player) && !claim.getUUID().equals(player.getUniqueId()) && !instance.getPlayerMain().checkPermPlayer(player, "scs.bypass.guiteleport")) return;
		            instance.executeEntitySync(player, () -> player.closeInventory());
		        	instance.getMain().goClaim(player, cPlayer.getMapLoc(clickedSlot));
		        	return;
        		}
        		return;
        	}
        	if(event.getClick() == ClickType.SHIFT_LEFT) {
        		if(instance.getSettings().getBooleanSetting("economy")) {
                	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.buy")) return;
                	// The owner by account: a name released by its old owner can be someone else's.
        			if(claim.getUUID().equals(player.getUniqueId())) {
        				player.sendMessage(instance.getLanguage().getMessage("cant-buy-your-own-claim"));
        				return;
        			}
            		if(claim.getSale()) {
        	            double price = claim.getPrice();
        	            double balance = instance.getVault().getPlayerBalance(player);
        	            // Money checking (checked again when it is taken)
        	            if (balance < price) {
        	            	player.sendMessage(instance.getLanguage().getMessage("buy-but-not-enough-money"));
        	                return;
        	            }
        		        // Check if the player can claim
        		        if (!cPlayer.canClaim()) {
        		        	player.sendMessage(instance.getLanguage().getMessage("cant-claim-anymore"));
        		            return;
        		        }
                        // Check if player can claim with all these chunks (total)
                        if (!cPlayer.canClaimTotalWithNumber(instance.getMain().countPlayerChunks(player.getUniqueId())+claim.getChunks().size())) {
                        	player.sendMessage(instance.getLanguage().getMessage("cant-claim-with-so-many-chunks"));
                            return;
                        }
                        // The claim distance, as for /claim buy (this menu skipped it): no claim of someone else near this one
                        instance.getMain().isAreaClaimFreeAround(claim, cPlayer.getClaimDistance(), player.getUniqueId())
                        	.thenAccept(free -> {
                        		if (!free) {
                        			instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("cannot-claim-because-claim-near")));
                        			return;
                        		}
                        		// Asked once (a second shift-click), then bought at the price shown: money first with its
                        		// answer checked, one purchase at a time, handed over only if still for sale
                        		instance.executeEntitySync(player, () -> {
                        			long shown = instance.getMain().confirmPurchase(player, claim, "buy-confirm-gui");
                        			if (shown >= 0) instance.getMain().buyClaim(player, claim, shown, () -> player.closeInventory());
                        		});
                        	})
                            .exceptionally(ex -> {
                                instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                                ex.printStackTrace();
                                return null;
                            });
            			return;
            		}
            		player.sendMessage(instance.getLanguage().getMessage("claim-is-not-in-sale"));
            		return;
        		}
        		player.sendMessage(instance.getLanguage().getMessage("economy-disabled"));
        		return;
        	}
        }
        return;
    }
    
	/**
     * Handles admin gestion main claim GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionMainGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
        event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem != null) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
        } else {
            return;
        }

        int clickedSlot = event.getSlot();
        
        if(clickedSlot == 21) {
        	new AdminGestionClaimsGui(player,1,"all",instance);
        	return;
        }
        
        if(clickedSlot == 22) {
        	new AdminGestionClaimsProtectedAreasGui(player,1,"all",instance);
        	return;
        }
        
        if(clickedSlot == 23) {
        	if (instance.getAutopurge() == null) {
        		// No purge without its settings: auto-purge is off in config.yml, or its duration is not valid.
        		player.sendMessage("§cThe purge is off: turn on auto-purge in config.yml with a valid auto-purge-time-without-login.");
        	} else {
        		// Off the server thread: the claims are copied first
        		ClaimPurge purge = instance.getAutopurge();
        		instance.executeAsync(() -> purge.purgeClaims(player));
        	}
        	player.closeInventory();
        	return;
        }
    }
    
    /**
     * Handles admin gestion claims GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimsGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        if (clickedSlot == 48) {
        	int page = cPlayer.getGuiPage();
        	if(page == 1) {
        		new AdminGestionMainGui(player,instance);
        		return;
        	}
        	page--;
            new AdminGestionClaimsGui(player,page,cPlayer.getFilter(),instance);
            return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
            new AdminGestionClaimsGui(player,page,cPlayer.getFilter(),instance);
            return;
        }
        
        if (clickedSlot == 49) {
        	String filter = cPlayer.getFilter();
        	if(filter.equals("all")) {
        		filter = "sales";
        	} else if (filter.equals("sales")) {
        		filter = "online";
        	} else if (filter.equals("online")) {
        		filter = "offline";
        	} else {
        		filter = "all";
        	}
            new AdminGestionClaimsGui(player,1,filter,instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	String filter = cPlayer.getFilter();
    		if(event.getClick() == ClickType.SHIFT_LEFT) {
    			String target = cPlayer.getMapString(clickedSlot);
    			instance.getMain().deleteAllClaims(target)
	    			.thenAccept(success -> {
	    				if(success) {
	        				new AdminGestionClaimsGui(player,1,filter,instance);
	        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("player-unclaim-other-all-claim-aclaim").replace("%player%", target)));
	        				Player pTarget = Bukkit.getPlayerExact(target);
	        				if(pTarget != null) {
	        					instance.executeEntitySync(pTarget, () -> pTarget.sendMessage(instance.getLanguage().getMessage("player-all-claim-unclaimed-by-admin").replace("%player%", player.getName())));
	        				}
	    				} else {
	    					instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
	    				}
	    			})
	    			.exceptionally(ex -> {
	    				instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
	    				ex.printStackTrace();
	    				return null;
	    			});
    			return;
    		}
    		if(event.getClick() == ClickType.LEFT) {
            	new AdminGestionClaimsOwnerGui(player,1,filter,cPlayer.getMapString(clickedSlot),instance);
            	return;
    		}
    		return;
        }
        return;
    }

    /**
     * Handles admin gestion claims owner GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimsOwnerGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        if (clickedSlot == 48) {
        	if(cPlayer.getGuiPage() == 1) {
        		new AdminGestionClaimsGui(player,1,"all",instance);
        		return;
        	}
        	int page = cPlayer.getGuiPage()-1;
            new AdminGestionClaimsOwnerGui(player,page,cPlayer.getFilter(),cPlayer.getOwner(),instance);
            return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
        	new AdminGestionClaimsOwnerGui(player,page,cPlayer.getFilter(),cPlayer.getOwner(),instance);
            return;
        }
        
        if (clickedSlot == 49) {
        	String filter = cPlayer.getFilter();
        	if(filter.equals("all")) {
        		filter = "sales";
        	} else {
        		filter = "all";
        	}
            new AdminGestionClaimsOwnerGui(player,1,filter,cPlayer.getOwner(),instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	Claim claim = cPlayer.getMapClaim(clickedSlot);
        	if(event.getClick() == ClickType.LEFT) {
            	new AdminGestionClaimMainGui(player,claim,instance);
	        	return;
        	}
        	if(event.getClick() == ClickType.SHIFT_LEFT) {
        		String owner = claim.getOwner();
        		String claim_name = claim.getName();
        		instance.getMain().deleteClaim(claim)
				.thenAccept(success -> {
					if (success) {
						instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("player-unclaim-other-claim-aclaim").replace("%name%", claim_name).replace("%player%", owner)));
        				Player target = Bukkit.getPlayerExact(owner);
        				if(target != null) {
        					instance.executeEntitySync(target, () -> target.sendMessage(instance.getLanguage().getMessage("player-claim-unclaimed-by-admin").replace("%name%", claim_name).replace("%player%", player.getName())));
        				}
        				new AdminGestionClaimsOwnerGui(player,cPlayer.getGuiPage(),cPlayer.getFilter(),owner,instance);
					} else {
						instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
					}
				})
		        .exceptionally(ex -> {
		            instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
		            ex.printStackTrace();
		            return null;
		        });
			return;
        	}
        }
        return;
    }
    
	/**
     * Handles admin gestion claim GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        String role = cPlayer.getFilter();
        if(claim == null || role == null) return;
        
        if(clickedSlot == 49) {
        	new AdminGestionClaimMainGui(player,claim,instance);
        	return;
        }
        
        if(clickedSlot == 50) {
        	instance.getMain().applyAllSettings(claim)
        		.thenAccept(success -> {
        			if (success) {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("apply-all-settings-success-aclaim").replace("%player%", claim.getOwner())));
                		String target = cPlayer.getOwner();
                    	if(target.equals("*")) {
                    		new AdminGestionClaimsProtectedAreasGui(player,1,cPlayer.getFilter(), instance);
                    		return;
                    	}
                    	new AdminGestionClaimsOwnerGui(player,1,cPlayer.getFilter(),target, instance);
        			} else {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
        			}
        		})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
        	return;
        }
        
        if (clickedSlot == 48) {
        	if(role.equals("visitors")) {
        		role = "members";
        	} else if (role.equals("members")) {
        		role = "natural";
        	} else {
        		role = "visitors";
        	}
            new AdminGestionClaimGui(player,claim,instance,role);
            return;
        }
        
        if(instance.getGuis().isAdminAllowedSlot(clickedSlot,role)) {
        	ItemMeta meta = clickedItem.getItemMeta();
            if (meta != null && meta.hasLore()) {
            	String title = meta.getDisplayName();
                List<String> lore = meta.getLore();
                String check = lore.get(lore.size()-1);
                if(check.equals(instance.getLanguage().getMessage("choice-setting-disabled"))) return;
                String action = instance.getGuis().getAdminSlotPerm(clickedSlot,role);
                if(!instance.getPlayerMain().checkPermPlayer(player, "scs.setting."+action)) return;
                if(title.contains(instance.getLanguage().getMessage("status-enabled"))){
                	instance.getMain().updatePerm(claim, action, false, role)
                		.thenAccept(success -> {
                			if (success) {
                            	// The menu's item, changed on the player's thread
                            	instance.executeEntitySync(player, () -> {
	                            	meta.setDisplayName(title.replace(instance.getLanguage().getMessage("status-enabled"), instance.getLanguage().getMessage("status-disabled")));
	                            	lore.remove(lore.size()-1);
	                            	lore.add(instance.getLanguage().getMessage("choice-disabled"));
	                            	meta.setLore(lore);
	                            	clickedItem.setItemMeta(meta);
                            	});
                			} else {
                				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
                			}
                		})
                        .exceptionally(ex -> {
                            instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                            ex.printStackTrace();
                            return null;
                        });
                    return;
                }
                instance.getMain().updatePerm(claim, action, true, role)
                	.thenAccept(success -> {
                		if (success) {
                        	// The menu's item, changed on the player's thread
                        	instance.executeEntitySync(player, () -> {
	                        	meta.setDisplayName(title.replace(instance.getLanguage().getMessage("status-disabled"), instance.getLanguage().getMessage("status-enabled")));
	                        	lore.remove(lore.size()-1);
	                        	lore.add(instance.getLanguage().getMessage("choice-enabled"));
	                        	meta.setLore(lore);
	                        	clickedItem.setItemMeta(meta);
                        	});
                		} else {
                			instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
                		}
                	})
                    .exceptionally(ex -> {
                        instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                        ex.printStackTrace();
                        return null;
                    });
                return;
            }
        }
        return;
    }
    
    /**
     * Handles admin gestion claim members GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimMembersGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null) return;
        
        if (clickedSlot == 48) {
        	int page = cPlayer.getGuiPage();
            new AdminGestionClaimMembersGui(player,claim,page-1,instance);
            return;
        }
        
        if(clickedSlot == 49) {
        	new AdminGestionClaimMainGui(player,claim,instance);
        	return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
            new AdminGestionClaimMembersGui(player,claim,page,instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	String targetName = cPlayer.getMapString(clickedSlot);
        	String owner_claim = claim.getOwner();
        	String claimName = claim.getName();
        	if(targetName.equals(owner_claim) && !owner_claim.equals("*")) return;
    		String message = instance.getLanguage().getMessage("remove-member-success-aclaim").replace("%player%", targetName).replace("%claim-name%", claimName).replace("%owner%", owner_claim);
    		String targetMessage = owner_claim.equalsIgnoreCase("*") ?
    				instance.getLanguage().getMessage("remove-claim-protected-area-player").replace("%claim-name%", claimName) :
    				instance.getLanguage().getMessage("remove-claim-player").replace("%claim-name%", claimName).replace("%owner%", owner_claim);
    		instance.getMain().removeClaimMember(claim, targetName)
    			.thenAccept(success -> {
    				if (success) {
    					instance.executeEntitySync(player, () -> player.sendMessage(message));
                        int page = cPlayer.getGuiPage();
                    	new AdminGestionClaimMembersGui(player,claim,page,instance);
            			Player target = Bukkit.getPlayerExact(targetName);
            			if(target != null && target.isOnline()) {
            				instance.executeEntitySync(target, () -> target.sendMessage(targetMessage));
            			}
    				} else {
    					instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
    				}
    			})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
            return;
        }
        return;
    }
    
    /**
     * Handles admin gestion claim bans GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimBansGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null) return;
        
        if (clickedSlot == 48) {
        	int page = cPlayer.getGuiPage();
            new AdminGestionClaimBansGui(player,claim,page-1,instance);
            return;
        }
        
        if(clickedSlot == 49) {
        	new AdminGestionClaimMainGui(player,claim,instance);
        	return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
            new AdminGestionClaimBansGui(player,claim,page,instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	String targetName = cPlayer.getMapString(clickedSlot);
        	String owner_claim = claim.getOwner();
        	String claimName = claim.getName();
        	if(targetName.equals(player.getName())) return;
    		String message = instance.getLanguage().getMessage("remove-ban-success-aclaim").replace("%player%", targetName).replace("%claim-name%", claim.getName()).replace("%owner%", owner_claim);
    		String targetMessage = owner_claim.equalsIgnoreCase("*") ?
    				instance.getLanguage().getMessage("unbanned-claim-protected-area-player").replace("%claim-name%", claimName) :
    				instance.getLanguage().getMessage("unbanned-claim-player").replace("%claim-name%", claimName).replace("%owner%", owner_claim);
    		instance.getMain().removeClaimBan(claim, targetName)
    			.thenAccept(success -> {
    				if (success) {
    					instance.executeEntitySync(player, () -> player.sendMessage(message));
                        int page = cPlayer.getGuiPage();
                    	new AdminGestionClaimBansGui(player,claim,page,instance);
            			Player target = Bukkit.getPlayerExact(targetName);
            			if(target != null && target.isOnline()) {
            				instance.executeEntitySync(target, () -> target.sendMessage(targetMessage));
            			}
    				} else {
    					instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
    				}
    			})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
            return;
        }
        return;
    }
    
    /**
     * Handles admin gestion claims protected areas GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimsProtectedAreasGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        if (clickedSlot == 48) {
        	if(cPlayer.getGuiPage() == 1) {
        		new AdminGestionMainGui(player,instance);
        		return;
        	}
        	int page = cPlayer.getGuiPage()-1;
            new AdminGestionClaimsProtectedAreasGui(player,page,cPlayer.getFilter(),instance);
            return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
        	new AdminGestionClaimsProtectedAreasGui(player,page,cPlayer.getFilter(),instance);
            return;
        }
        
        if (clickedSlot == 49) {
        	String filter = cPlayer.getFilter();
        	if(filter.equals("all")) {
        		filter = "sales";
        	} else {
        		filter = "all";
        	}
            new AdminGestionClaimsProtectedAreasGui(player,1,filter,instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	Claim claim = cPlayer.getMapClaim(clickedSlot);
        	if(event.getClick() == ClickType.LEFT) {
            	new AdminGestionClaimMainGui(player,claim,instance);
	        	return;
        	}
        	if(event.getClick() == ClickType.SHIFT_LEFT) {
        		instance.getMain().deleteClaim(claim)
        			.thenAccept(success -> {
        				if (success) {
        					instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("delete-claim-protected-area")));
        					new AdminGestionClaimsProtectedAreasGui(player,cPlayer.getGuiPage(),cPlayer.getFilter(),instance);
        				} else {
        					instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
        				}
        			})
        	        .exceptionally(ex -> {
        	            instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
        	            ex.printStackTrace();
        	            return null;
        	        });
        	}
        	return;
        }
        return;
    }
    
	/**
     * Handles admin gestion claim main GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimMainGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null) return;
        
        if(clickedSlot == 20) {
        	new AdminGestionClaimBansGui(player,claim,1,instance);
        	return;
        }
        
        if(clickedSlot == 30) {
        	new AdminGestionClaimMembersGui(player,claim,1,instance);
        	return;
        }
        
        if(clickedSlot == 29) {
        	new AdminGestionClaimGui(player,claim,instance,"visitors");
        	return;
        }
        
        if(clickedSlot == 32) {
        	new AdminGestionClaimChunksGui(player,claim,1,instance);
        	return;
        }
        
        if(clickedSlot == 33) {
        	player.closeInventory();
        	instance.getMain().goClaim(player, claim.getLocation());
        	return;
        }
        
        if(clickedSlot == 24) {
        	player.closeInventory();
        	if(claim.getOwner().equalsIgnoreCase("*")) {
        		Bukkit.dispatchCommand(player, "parea unclaim "+claim.getName());
        	} else {
        		Bukkit.dispatchCommand(player, "scs player unclaim "+claim.getOwner()+" " +claim.getName());
        	}
        	return;
        }
        
        if(clickedSlot == 49) {
        	String owner = claim.getOwner();
        	if(owner.equals("*")) {
        		new AdminGestionClaimsProtectedAreasGui(player,1,"all",instance);
        	} else {
        		new AdminGestionClaimsOwnerGui(player,1,"all",claim.getOwner(),instance);
        	}
        	return;
        }
        
        return;
    }
    
    /**
     * Handles admin gestion claim chunks GUI click events.
     * @param event the inventory click event.
     * @param player the player clicking in the inventory.
     * @param cPlayer the CPlayer object for the player.
     */
    private void handleAdminGestionClaimChunksGuiClick(InventoryClickEvent event, Player player, CPlayer cPlayer) {
    	event.setCancelled(true);
        ItemStack clickedItem = event.getCurrentItem();
        if(clickedItem != null) { player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f); } else { return; }
        int clickedSlot = event.getSlot();
        
        Claim claim = cPlayer.getClaim();
        if(claim == null) return;
        
        if (clickedSlot == 48) {
        	int page = cPlayer.getGuiPage();
            new AdminGestionClaimChunksGui(player,claim,page-1,instance);
            return;
        }
        
        if (clickedSlot == 49) {
            new AdminGestionClaimMainGui(player,claim,instance);
            return;
        }
        
        if (clickedSlot == 50) {
        	int page = cPlayer.getGuiPage()+1;
            new AdminGestionClaimChunksGui(player,claim,page,instance);
            return;
        }
        
        if(clickedSlot >= 0 && clickedSlot <= 44) {
        	String chunk = cPlayer.getMapString(clickedSlot);
        	if (!instance.getPlayerMain().checkPermPlayer(player, "scs.command.claim.delchunk")) return;
        	if (claim.getChunks().size() == 1) return;
        	instance.getMain().removeClaimChunk(claim, chunk)
        		.thenAccept(success -> {
        			if (success) {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("delete-chunk-success").replace("%chunk%", "["+chunk+"]").replace("%claim-name%", claim.getName())));
        	            int page = cPlayer.getGuiPage();
        	        	new AdminGestionClaimChunksGui(player,claim,page,instance);
        			} else {
        				instance.executeEntitySync(player, () -> player.sendMessage(instance.getLanguage().getMessage("error")));
        			}
        		})
                .exceptionally(ex -> {
                    instance.getLogger().severe("Async GUI operation failed: " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
            return;
        }
        return;
    }
}
