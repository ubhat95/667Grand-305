package stash;

import home.Http;

/** One thing you own and where it is: a room and a spot (location) in that room. */
final class Item {
    String id, name, room, location, quantity, notes;   // location = the spot inside the room
    boolean hasPhoto;
    long updated;

    /** JSON for the phone app. The photo URL is relative to /stash/. */
    String toJson() {
        return "{\"id\":" + Http.json(id) + ",\"name\":" + Http.json(name) + ",\"room\":" + Http.json(room) + ",\"location\":" + Http.json(location)
            + ",\"quantity\":" + Http.json(quantity) + ",\"notes\":" + Http.json(notes)
            + ",\"photo\":" + (hasPhoto ? Http.json("photos/" + id + ".jpg?v=" + updated) : "null")
            + ",\"updated\":" + updated + "}";
    }
}
