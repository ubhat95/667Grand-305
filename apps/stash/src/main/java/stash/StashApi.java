package stash;

import com.sun.net.httpserver.HttpExchange;
import home.Http;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Stash's HTTP API, under /stash/:
 *
 * <pre>
 *   GET  api/items?q=...          list or search items
 *   POST api/items                add (form: name, room, location, quantity, notes, photo)
 *   POST api/items/{id}           edit (only the fields sent)
 *   POST api/items/{id}/delete    delete
 *   GET  photos/{id}.jpg          an item's photo
 * </pre>
 */
final class StashApi {

    private final String base;
    private final ItemStore items;
    private final PhotoStore photos;

    StashApi(String base, ItemStore items, PhotoStore photos) {
        this.base = base;
        this.items = items;
        this.photos = photos;
    }

    void handleItems(HttpExchange ex) throws Exception {
        String rest = ex.getRequestURI().getPath().substring((base + "api/items").length()); // "", "/{id}", "/{id}/delete"
        String[] parts = rest.split("/");
        String id = parts.length > 1 && !parts[1].isEmpty() ? parts[1] : null;
        String action = parts.length > 2 ? parts[2] : null;

        if (ex.getRequestMethod().equals("GET") && id == null) {
            String q = Http.parseForm(ex.getRequestURI().getRawQuery()).getOrDefault("q", "");
            Http.sendJson(ex, 200, toJson(Search.run(items.all(), q)));
            return;
        }
        if (!ex.getRequestMethod().equals("POST")) { Http.sendJson(ex, 405, "{\"error\":\"Method not allowed\"}"); return; }

        Map<String, String> f = Http.parseForm(Http.readBody(ex));
        synchronized (this) {
            if (id == null) { add(ex, f); return; }
            Item it = items.get(id);
            if (it == null) { Http.sendJson(ex, 404, "{\"error\":\"That item no longer exists.\"}"); return; }
            if ("delete".equals(action)) {
                items.delete(id);
                photos.delete(id);
                Http.sendJson(ex, 200, "{\"ok\":true}");
            } else {
                edit(ex, it, f);
            }
        }
    }

    private void add(HttpExchange ex, Map<String, String> f) throws Exception {
        String name = clean(f.get("name"), 200), room = clean(f.get("room"), 100), loc = clean(f.get("location"), 300);
        if (name.isEmpty() || room.isEmpty() || loc.isEmpty()) { Http.sendJson(ex, 400, "{\"error\":\"Add what it is, the room and where in the room.\"}"); return; }
        Item it = new Item();
        it.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        it.name = name;
        it.room = room;
        it.location = loc;
        it.quantity = clean(f.get("quantity"), 40);
        it.notes = clean(f.get("notes"), 2000);
        it.updated = System.currentTimeMillis();
        applyPhoto(it, f.get("photo"));
        items.insert(it);
        Http.sendJson(ex, 201, it.toJson());
    }

    private void edit(HttpExchange ex, Item it, Map<String, String> f) throws Exception {
        if (f.containsKey("name")) { String v = clean(f.get("name"), 200); if (!v.isEmpty()) it.name = v; }
        if (f.containsKey("room")) { String v = clean(f.get("room"), 100); if (!v.isEmpty()) it.room = v; }
        if (f.containsKey("location")) { String v = clean(f.get("location"), 300); if (!v.isEmpty()) it.location = v; }
        if (f.containsKey("quantity")) it.quantity = clean(f.get("quantity"), 40);
        if (f.containsKey("notes")) it.notes = clean(f.get("notes"), 2000);
        applyPhoto(it, f.get("photo"));
        it.updated = System.currentTimeMillis();
        items.update(it);
        Http.sendJson(ex, 200, it.toJson());
    }

    /** photo is a data URL (new photo), "remove", or absent (no change). */
    private void applyPhoto(Item it, String photo) throws IOException {
        if (photo == null) return;
        if (photo.equals("remove")) { photos.delete(it.id); it.hasPhoto = false; }
        else if (photos.save(it.id, photo)) it.hasPhoto = true;
    }

    void handlePhoto(HttpExchange ex) throws IOException {
        Path p = photos.file(ex.getRequestURI().getPath().substring((base + "photos/").length()));
        if (p == null || !Files.exists(p)) { Http.sendText(ex, 404, "Not found"); return; }
        byte[] b = Files.readAllBytes(p);
        ex.getResponseHeaders().set("Content-Type", "image/jpeg");
        ex.getResponseHeaders().set("Cache-Control", "max-age=31536000");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
        ex.close();
    }

    static String toJson(List<Item> list) {
        return "[" + list.stream().map(Item::toJson).collect(Collectors.joining(",")) + "]";
    }

    static String clean(String s, int max) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
