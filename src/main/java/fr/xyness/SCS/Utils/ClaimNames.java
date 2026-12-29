package fr.xyness.SCS.Utils;

import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The name a claim takes when it changes hands.
 */
public final class ClaimNames {

    /** The names the plugin gives on its own: "claim-" and the owner's claim number. */
    private static final Pattern NUMBERED = Pattern.compile("claim-\\d+");

    private ClaimNames() {}

    /**
     * Whether a name is one the plugin gave ("claim-3"), not one the owner chose.
     *
     * @param name the name
     * @return true for a numbered name
     */
    public static boolean isNumbered(String name) {
        return name != null && NUMBERED.matcher(name).matches();
    }

    /**
     * The name a bought claim takes with its new owner.
     *
     * <p>The name the seller gave it, kept. When the buyer already has a claim of that name: the first of
     * "name-2", "name-3"... they do not have. A numbered name ("claim-3") was the seller's numbering, not a
     * name: the claim takes the buyer's next number, as a new claim of theirs would (kept, "claim-3" would
     * meet the buyer's own claim-3 when they make it).</p>
     *
     * @param name  the claim's name with its seller
     * @param newId the claim's number with the buyer
     * @param free  whether the buyer has no claim of a name (case ignored)
     * @return the claim's name with the buyer
     */
    public static String forNewOwner(String name, int newId, Predicate<String> free) {
        if (name == null || name.isBlank() || isNumbered(name)) return "claim-" + newId;
        if (free.test(name)) return name;
        for (int n = 2; ; n++) {
            String candidate = name + "-" + n;
            if (free.test(candidate)) return candidate;
        }
    }
}
