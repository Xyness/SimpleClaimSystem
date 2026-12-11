package fr.xyness.SCS;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.potion.PotionEffectType;

/**
 * Constants of the server's API that changed names, found by name when the plugin starts: the new name first, then
 * the old one. The plugin is built against the 1.20.4 API; read straight from the code, a renamed constant
 * (Particle.REDSTONE is DUST since 1.20.5, Attribute.GENERIC_ARMOR is ARMOR since 1.21.2) only works on recent
 * servers because Paper rewrites the old names in the plugin's classes, which it does not with
 * -Dpaper.disableOldApiSupport. Found here, the same jar runs from 1.18 to 26.x without that rewriting.
 */
public final class Compat {

    private Compat() {}

    /** The colored dust particle (DUST since 1.20.5, REDSTONE before). */
    public static final Particle DUST = constant(Particle.class, "DUST", "REDSTONE");

    /** The armor attribute (ARMOR since 1.21.2, GENERIC_ARMOR before). */
    public static final Attribute ARMOR = constant(Attribute.class, "ARMOR", "GENERIC_ARMOR");

    /**
     * The flag that hides the effects of a potion and the like (HIDE_ADDITIONAL_TOOLTIP since 1.20.5,
     * HIDE_ITEM_SPECIFICS on Paper 1.20, HIDE_POTION_EFFECTS before).
     */
    public static final ItemFlag HIDE_ADDITIONAL_TOOLTIP = constant(ItemFlag.class, "HIDE_ADDITIONAL_TOOLTIP", "HIDE_ITEM_SPECIFICS", "HIDE_POTION_EFFECTS");

    /** The harmful effects a potion thrown in a claim must not give its visitors (DARKNESS only exists since 1.19). */
    public static final List<PotionEffectType> HARMFUL_EFFECTS = effects(
            new String[] { "INSTANT_DAMAGE", "HARM" },
            new String[] { "POISON" },
            new String[] { "WITHER" },
            new String[] { "SLOWNESS", "SLOW" },
            new String[] { "WEAKNESS" },
            new String[] { "BLINDNESS" },
            new String[] { "HUNGER" },
            new String[] { "MINING_FATIGUE", "SLOW_DIGGING" },
            new String[] { "LEVITATION" },
            new String[] { "NAUSEA", "CONFUSION" },
            new String[] { "DARKNESS" });

    /**
     * Entity types renamed in 1.20.5, as {old name, new name}: a list in config.yml can hold either, whatever the
     * version the server runs.
     */
    private static final String[][] ENTITY_RENAMES = {
            { "PIG_ZOMBIE", "ZOMBIFIED_PIGLIN" },
            { "DROPPED_ITEM", "ITEM" },
            { "LEASH_HITCH", "LEASH_KNOT" },
            { "ENDER_SIGNAL", "EYE_OF_ENDER" },
            { "THROWN_EXP_BOTTLE", "EXPERIENCE_BOTTLE" },
            { "PRIMED_TNT", "TNT" },
            { "FIREWORK", "FIREWORK_ROCKET" },
            { "MINECART_COMMAND", "COMMAND_BLOCK_MINECART" },
            { "MINECART_CHEST", "CHEST_MINECART" },
            { "MINECART_FURNACE", "FURNACE_MINECART" },
            { "MINECART_TNT", "TNT_MINECART" },
            { "MINECART_HOPPER", "HOPPER_MINECART" },
            { "MINECART_MOB_SPAWNER", "SPAWNER_MINECART" },
            { "MUSHROOM_COW", "MOOSHROOM" },
            { "SNOWMAN", "SNOW_GOLEM" },
            { "FISHING_HOOK", "FISHING_BOBBER" },
            { "LIGHTNING", "LIGHTNING_BOLT" },
            { "ENDER_CRYSTAL", "END_CRYSTAL" } };

    /**
     * The first of these public constants that this server's API has, read by reflection: a field missing from the
     * running version is skipped instead of failing the class that names it.
     *
     * @param type the class or interface that holds the constants
     * @param names the names to try, the newest first
     * @return the constant, or null when the server has none of them
     */
    public static <T> T constant(Class<T> type, String... names) {
        for (String name : names) {
            try {
                Field field = type.getField(name);
                if (!Modifier.isStatic(field.getModifiers())) continue;
                Object value = field.get(null);
                if (type.isInstance(value)) return type.cast(value);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // not a constant of this version
            }
        }
        return null;
    }

    /**
     * The entity type a name of config.yml stands for, under its name or under the name it had before or after
     * the 1.20.5 renames (MINECART_CHEST and CHEST_MINECART are the same type).
     *
     * @param name the name, in upper case
     * @return the entity type, or null when this version has none by that name
     */
    public static EntityType entityType(String name) {
        EntityType type = constant(EntityType.class, name);
        if (type != null) return type;
        for (String[] rename : ENTITY_RENAMES) {
            if (rename[0].equals(name)) return constant(EntityType.class, rename[1]);
            if (rename[1].equals(name)) return constant(EntityType.class, rename[0]);
        }
        return null;
    }

    private static List<PotionEffectType> effects(String[]... names) {
        List<PotionEffectType> effects = new ArrayList<>();
        for (String[] alternatives : names) {
            PotionEffectType type = constant(PotionEffectType.class, alternatives);
            if (type != null) effects.add(type);
        }
        return Collections.unmodifiableList(effects);
    }
}
