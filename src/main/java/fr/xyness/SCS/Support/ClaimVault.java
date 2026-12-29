package fr.xyness.SCS.Support;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/**
 * This class handles the integration with the Vault economy system.
 *
 * <p>Accounts are reached by player (UUID), never by name: a name can belong to someone else by now. Money that
 * leaves an account is only counted as gone when the economy says the whole amount was taken.</p>
 */
public class ClaimVault {




	/** The economy instance provided by Vault. */
	private Economy econ;

	public ClaimVault() {}

	/** With a given economy (tests). */
	ClaimVault(Economy econ) {
		this.econ = econ;
	}




	/**
	 * Sets up the economy by hooking into Vault.
	 *
	 * @return true if the economy was successfully set up, false otherwise.
	 */
	public boolean setupEconomy() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        econ = rsp.getProvider();
        return econ != null;
    }

	/**
	 * Gets the balance of a player.
	 *
	 * @param player the player (online or not).
	 * @return the balance of the player.
	 */
	public double getPlayerBalance(OfflinePlayer player) {
		return econ.getBalance(player);
	}

	/**
	 * Takes money from a player's account.
	 *
	 * @param player the player (online or not).
	 * @param money the amount of money to take.
	 * @return true only if the economy took the whole amount: nothing may be handed over otherwise.
	 */
	public boolean withdraw(OfflinePlayer player, double money) {
		// NaN or Infinity (a cost written so in config.yml) is never sent to the economy: refused
		if (!Double.isFinite(money)) return false;
		if (money <= 0) return true;
		EconomyResponse response = econ.withdrawPlayer(player, money);
		return response != null && response.transactionSuccess();
	}

	/**
	 * Gives money to a player's account.
	 *
	 * @param player the player (online or not).
	 * @param money the amount of money to give.
	 * @return true if the economy accepted the deposit.
	 */
	public boolean deposit(OfflinePlayer player, double money) {
		if (!Double.isFinite(money)) return false;
		if (money <= 0) return true;
		EconomyResponse response = econ.depositPlayer(player, money);
		return response != null && response.transactionSuccess();
	}
}
