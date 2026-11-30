package stash;

import home.Http;

/** One thing you own and where it is. */
final class Item {
    String id, name, location, quantity, notes;
    boolean hasPhoto;
    long updated;

    /** JSON for the phone app. The photo URL is relative to /stash/. */
    String toJson() {
        return "{\"id\":" + Http.json(id) + ",\"name\":" + Http.json(name) + ",\"location\":" + Http.json(location)
            + ",\"quantity\":" + Http.json(quantity) + ",\"notes\":" + Http.json(notes)
            + ",\"photo\":" + (hasPhoto ? Http.json("photos/" + id + ".jpg?v=" + updated) : "null")
            + ",\"updated\":" + updated + "}";
    }
}
