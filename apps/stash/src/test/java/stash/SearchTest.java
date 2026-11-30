package stash;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SearchTest {

    static Item item(String name, String location, String notes, long updated) {
        Item it = new Item();
        it.id = Long.toHexString(updated); it.name = name; it.location = location;
        it.quantity = ""; it.notes = notes; it.updated = updated;
        return it;
    }

    final Item passport = item("Passport", "Desk drawer", "blue cover", 1);
    final Item batteries = item("AA batteries", "Kitchen drawer", "", 2);
    final Item drill = item("Cordless drill", "Garage shelf", "with batteries", 3);
    final List<Item> all = List.of(drill, batteries, passport);

    @Test void blankQueryReturnsEverything() {
        assertEquals(all, Search.run(all, "  "));
    }

    @Test void ignoresQuestionWords() {
        assertEquals(List.of(passport), Search.run(all, "where is my passport?"));
    }

    @Test void pluralsMatchSingular() {
        assertEquals(batteries, Search.run(all, "battery").get(0));
    }

    @Test void nameMatchesRankAboveNotes() {
        assertEquals(List.of(batteries, drill), Search.run(all, "batteries"));
    }

    @Test void everyWordMustMatch() {
        assertTrue(Search.run(all, "passport garage").isEmpty());
    }

    @Test void searchesLocations() {
        assertEquals(List.of(drill), Search.run(all, "garage"));
    }
}
