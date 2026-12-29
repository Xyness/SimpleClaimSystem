package fr.xyness.SCS.Support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/** F10: a cost that is not a finite number never reaches the economy; the economy's answer is checked. */
class ClaimVaultTest {

    private final List<String> calls = new ArrayList<>();

    private Economy economy(ResponseType answer) {
        return (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[] {Economy.class}, (proxy, method, args) -> {
            if (method.getName().equals("withdrawPlayer") || method.getName().equals("depositPlayer")) {
                double amount = (double) args[1];
                calls.add(method.getName() + " " + amount);
                return answer == null ? null : new EconomyResponse(amount, 0, answer, answer == ResponseType.SUCCESS ? "" : "refused");
            }
            throw new UnsupportedOperationException(method.getName());
        });
    }

    @Test
    void notFiniteAmountsAreRefusedWithoutCallingTheEconomy() {
        ClaimVault vault = new ClaimVault(economy(ResponseType.SUCCESS));
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertFalse(vault.withdraw(null, bad));
            assertFalse(vault.deposit(null, bad));
        }
        assertTrue(calls.isEmpty(), calls.toString());
    }

    @Test
    void zeroOrLessCostsNothing() {
        ClaimVault vault = new ClaimVault(economy(ResponseType.FAILURE));
        assertTrue(vault.withdraw(null, 0));
        assertTrue(vault.withdraw(null, -5));
        assertTrue(vault.deposit(null, 0));
        assertTrue(calls.isEmpty(), calls.toString());
    }

    @Test
    void theEconomysAnswerDecides() {
        assertTrue(new ClaimVault(economy(ResponseType.SUCCESS)).withdraw(null, 12.5));
        assertFalse(new ClaimVault(economy(ResponseType.FAILURE)).withdraw(null, 12.5));
        assertFalse(new ClaimVault(economy(null)).deposit(null, 3));
        assertEquals(List.of("withdrawPlayer 12.5", "withdrawPlayer 12.5", "depositPlayer 3.0"), calls);
    }
}
