package stash;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rooms of the home, and splitting an old free-text place into room + spot. */
final class Rooms {

    private Rooms() {}

    /** Offered in the Room dropdown even before anything is saved there. Keep in sync with js/stash.js. */
    static final List<String> COMMON = List.of(
        "Kitchen", "Living room", "Dining room", "Bedroom", "Guest room", "Bathroom", "Office",
        "Hall", "Closet", "Laundry room", "Garage", "Basement", "Attic", "Balcony", "Storage");

    /** Spot used when an old place names only a room. */
    static final String GENERAL = "General";

    /** Used when an old place does not name a room. */
    static final String UNSORTED = "Unsorted";

    private static final List<String> LONGEST_FIRST = COMMON.stream()
        .sorted((a, b) -> b.length() - a.length()).toList();

    /**
     * Splits a free-text place from before rooms existed, e.g. "Kitchen drawer" becomes
     * room "Kitchen" and spot "drawer"; "Desk drawer" becomes "Unsorted" and "Desk drawer".
     *
     * @return {room, spot}
     */
    static String[] split(String place) {
        String p = place == null ? "" : place.strip();
        // The room named first wins ("Hall closet" is the closet in the hall); on a tie, the longer name.
        String room = null;
        Matcher best = null;
        for (String r : LONGEST_FIRST) {
            Matcher m = Pattern.compile("\\b" + Pattern.quote(r.toLowerCase(Locale.ROOT)) + "s?\\b")
                .matcher(p.toLowerCase(Locale.ROOT));
            if (m.find() && (best == null || m.start() < best.start())) { room = r; best = m; }
        }
        if (best != null) {
            String spot = (p.substring(0, best.start()) + " " + p.substring(best.end()))
                .replaceAll("\\s{2,}", " ")
                .replaceAll("(?i)\\s+(in|on|at|of|by)(\\s+(the|my|our))?\\s*$", "")      // "shelf in the" -> "shelf"
                .replaceAll("^[\\s,;:–—-]+|[\\s,;:–—-]+$", "");
            return new String[] { room, spot.isEmpty() ? GENERAL : capitalize(spot) };
        }
        String[] parts = p.split("\\s*(,|;| - | – | — )\\s*", 2);
        if (parts.length == 2 && !parts[0].isEmpty() && !parts[1].isEmpty())
            return new String[] { capitalize(parts[0]), capitalize(parts[1]) };
        return new String[] { UNSORTED, p };
    }

    static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
