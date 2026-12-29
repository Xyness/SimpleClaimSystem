package fr.xyness.SCS.Utils;

/**
 * Version numbers like "1.13.6": compared part by part, as numbers.
 */
public final class Versions {

    private Versions() {}

    /**
     * Whether a published version is newer than the one running.
     *
     * @param remote the version published (may be null or blank: never newer)
     * @param local the version running
     * @return true only if remote is above local
     */
    public static boolean isNewer(String remote, String local) {
        if (remote == null || remote.isBlank() || local == null) return false;
        String[] r = remote.trim().split("[.\\-]");
        String[] l = local.trim().split("[.\\-]");
        for (int i = 0; i < Math.max(r.length, l.length); i++) {
            long a = i < r.length ? number(r[i]) : 0;
            long b = i < l.length ? number(l[i]) : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    /** The number a part starts with ("6" in "6b"), 0 if none. */
    private static long number(String part) {
        int end = 0;
        while (end < part.length() && end < 18 && Character.isDigit(part.charAt(end))) end++;
        return end == 0 ? 0 : Long.parseLong(part.substring(0, end));
    }
}
