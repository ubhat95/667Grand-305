package stash;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Simple word matching: "where is my passport" finds items named passport.
 * js/stash.js runs the same logic on the phone so search also works offline.
 * A smarter search can be added later in front of this one, falling back to it.
 */
final class Search {

    private Search() {}

    static final Set<String> STOP = Set.of(
        "where", "is", "are", "my", "the", "a", "an", "did", "i", "put", "keep", "kept",
        "do", "have", "we", "our", "any", "find", "of", "to", "what", "about", "how", "many", "much", "some");

    /** Items matching the query, best first. A blank query returns all items unchanged. */
    static List<Item> run(List<Item> items, String query) {
        if (query == null || query.isBlank()) return items;
        List<String> terms = terms(query);
        Map<Item, Integer> scores = new HashMap<>();
        for (Item it : items) { int s = score(it, terms); if (s > 0) scores.put(it, s); }
        return scores.entrySet().stream()
            .sorted((a, b) -> !a.getValue().equals(b.getValue()) ? b.getValue() - a.getValue()
                                                                 : Long.compare(b.getKey().updated, a.getKey().updated))
            .map(Map.Entry::getKey)
            .collect(Collectors.toList());
    }

    static String stem(String w) {
        if (w.length() > 4 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 3 && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("sses")))
            return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
            if (!w.isEmpty()) out.add(stem(w));
        return out;
    }

    static List<String> terms(String query) {
        List<String> all = words(query);
        List<String> terms = all.stream().filter(w -> !STOP.contains(w)).collect(Collectors.toList());
        return terms.isEmpty() ? all : terms;
    }

    /** How well an item matches; 0 means no match. Every term must match; name hits count most. */
    static int score(Item it, List<String> terms) {
        List<String> name = words(it.name), notes = words(it.notes);
        List<String> loc = words(it.room + " " + it.location);
        int total = 0;
        for (String t : terms) {
            int s = 0;
            if (name.contains(t)) s = 10;
            else if (name.stream().anyMatch(w -> w.startsWith(t) || (t.length() > 3 && w.contains(t)))) s = 6;
            else if (notes.stream().anyMatch(w -> w.startsWith(t))) s = 3;
            else if (loc.stream().anyMatch(w -> w.startsWith(t))) s = 2;
            if (s == 0) return 0;
            total += s;
        }
        return total;
    }
}
