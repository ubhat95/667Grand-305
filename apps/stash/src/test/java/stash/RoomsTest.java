package stash;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class RoomsTest {

    static void check(String place, String room, String spot) {
        assertArrayEquals(new String[] { room, spot }, Rooms.split(place), place);
    }

    @Test void findsRoomNamedInThePlace() {
        check("Kitchen drawer", "Kitchen", "Drawer");
        check("Garage, top shelf", "Garage", "Top shelf");
        check("top shelf in the living room", "Living room", "Top shelf");
        check("Bedrooms closet", "Bedroom", "Closet");
    }

    @Test void longerRoomNamesWin() {
        check("Laundry room cabinet", "Laundry room", "Cabinet");
    }

    @Test void theRoomNamedFirstWins() {
        check("Hall closet", "Hall", "Closet");
        check("Kitchen, closet by the fridge", "Kitchen", "Closet by the fridge");
    }

    @Test void usesTheFirstPartWhenThereIsNoKnownRoom() {
        check("Study - blue box", "Study", "Blue box");
    }

    @Test void fallsBackToUnsorted() {
        check("Desk drawer", "Unsorted", "Desk drawer");
    }

    @Test void keepsThePlaceWhenItIsOnlyARoom() {
        check("Garage", "Garage", "General");
    }
}
