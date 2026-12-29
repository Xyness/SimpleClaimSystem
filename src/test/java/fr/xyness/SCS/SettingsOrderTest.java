package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.SettingsOrder;

class SettingsOrderTest {

    @Test
    void sameOrderKeepsTheCharacters() {
        List<String> order = List.of("Build", "Destroy", "Enter");
        assertEquals("101", SettingsOrder.remap(order, order, "101", "000"));
    }

    @Test
    void movedKeysAreReadByName() {
        List<String> before = List.of("Build", "Destroy", "Enter", "Fly");
        List<String> after = List.of("Enter", "Fly", "Build", "Destroy");
        // Build=1 Destroy=0 Enter=1 Fly=0
        assertEquals("1010", SettingsOrder.remap(before, after, "1010", "0000"));
        assertEquals("0110", SettingsOrder.remap(before, after, "1001", "0000"));
    }

    @Test
    void removedKeyDoesNotShiftTheOthers() {
        List<String> before = List.of("Build", "Destroy", "Enter", "Fly");
        List<String> after = List.of("Build", "Enter", "Fly");
        // Destroy removed: Enter keeps its 1, Fly its 0 (by position Enter would have taken Destroy's 0)
        assertEquals("110", SettingsOrder.remap(before, after, "1010", "000"));
    }

    @Test
    void newKeyTakesItsDefault() {
        List<String> before = List.of("Build", "Enter");
        List<String> after = List.of("Build", "Weather", "Enter");
        assertEquals("011", SettingsOrder.remap(before, after, "01", "010"));
    }

    @Test
    void shortStoredValueTakesDefaults() {
        List<String> order = List.of("Build", "Destroy", "Enter");
        assertEquals("101", SettingsOrder.remap(order, order, "1", "101"));
        assertEquals("001", SettingsOrder.remap(List.of("Build"), order, "0", "101"));
    }
}
