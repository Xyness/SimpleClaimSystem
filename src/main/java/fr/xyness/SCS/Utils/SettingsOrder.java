package fr.xyness.SCS.Utils;

import java.util.List;

/**
 * The claims' settings are stored by position: one character per setting, in the order of default-values-settings
 * in config.yml. When that order changes (a key moved, removed, or added in the middle), the stored characters are
 * read again by name, from the order they were written in.
 */
public final class SettingsOrder {

    private SettingsOrder() {}

    /**
     * The stored settings of one role, written in the old order, rewritten in the new order.
     *
     * @param oldOrder the setting names in the order the characters were written
     * @param newOrder the setting names in the order they are read now
     * @param bits the stored characters ('1' or '0')
     * @param defaultBits the default value of each setting of the new order, same length as newOrder
     * @return the characters in the new order; a setting the old order did not have takes its default value
     */
    public static String remap(List<String> oldOrder, List<String> newOrder, String bits, String defaultBits) {
        StringBuilder out = new StringBuilder(newOrder.size());
        for (int i = 0; i < newOrder.size(); i++) {
            int was = oldOrder.indexOf(newOrder.get(i));
            if (was >= 0 && was < bits.length()) {
                out.append(bits.charAt(was));
            } else {
                out.append(i < defaultBits.length() ? defaultBits.charAt(i) : '0');
            }
        }
        return out.toString();
    }
}
