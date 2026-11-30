package stash;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

import home.HomeServer;


/**
 * Stash: remember what you have and where it is.
 *
 * Everything lives in this app's folder: items in data/stash.db (SQLite), photos in
 * data/photos/. Data from older versions is moved in automatically on first start.
 *
 * API (all under /stash/):
 *   GET  api/items?q=...          list or search items
 *   POST api/items                add (form fields: name, location, quantity, notes, photo)
 *   POST api/items/{id}           edit
 *   POST api/items/{id}/delete    delete
 *   GET  photos/{id}.jpg          photo
 */
public final class StashApp implements HomeServer.App {

    private Path dir, photos, webDir;
    private Connection db;
    private String base;

    public String title() { return "Stash"; }
    public String blurb() { return "What you have and where it is"; }

    static final class Item {
        String id, name, location, quantity, notes;
        boolean hasPhoto;
        long updated;
    }

    // ---------- setup ----------

    public void start(HttpServer server, String base, Path appDir) throws Exception {
        this.base = base;
        this.webDir = appDir.resolve("web");
        this.dir = appDir.resolve("data");
        this.photos = dir.resolve("photos");
        Path repoRoot = appDir.getParent().getParent();
        moveFromSharedDataFolder(repoRoot.resolve("data").resolve("stash"));
        Files.createDirectories(photos);

        db = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("stash.db"));
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA busy_timeout = 5000");
            s.execute("""
                CREATE TABLE IF NOT EXISTS items (
                  id        TEXT PRIMARY KEY,
                  name      TEXT NOT NULL,
                  location  TEXT NOT NULL,
                  quantity  TEXT NOT NULL DEFAULT '',
                  notes     TEXT NOT NULL DEFAULT '',
                  has_photo INTEGER NOT NULL DEFAULT 0,
                  updated   INTEGER NOT NULL
                )""");
        }
        importOldFiles(dir);                        // items.tsv copied straight into apps/stash/data
        importOldFiles(repoRoot.resolve("data"));   // or into the top-level data folder

        server.createContext(base + "api/items", ex -> HomeServer.wrap(ex, this::handleApi));
        server.createContext(base + "photos/", ex -> HomeServer.wrap(ex, this::handlePhoto));
        server.createContext(base, ex -> HomeServer.wrap(ex, e -> HomeServer.serveStatic(e, base, webDir)));
    }

    /** Earlier this week data lived in <repo>/data/stash/. Move it into this app's folder. */
    private void moveFromSharedDataFolder(Path old) throws IOException {
        if (!Files.exists(old.resolve("stash.db")) || Files.exists(dir.resolve("stash.db"))) return;
        Files.createDirectories(dir);
        Files.move(old.resolve("stash.db"), dir.resolve("stash.db"));
        Path oldPhotos = old.resolve("photos");
        if (Files.isDirectory(oldPhotos)) {
            Files.createDirectories(photos);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(oldPhotos)) {
                for (Path p : ds) {
                    Path to = photos.resolve(p.getFileName().toString());
                    if (!Files.exists(to)) Files.move(p, to);
                }
            }
        }
        System.out.println("  Stash: moved your data from " + old + " into " + dir);
    }

    public String status() {
        int n = count();
        return n == 1 ? "1 item saved" : n + " items saved";
    }

    public synchronized void stop() {
        try { if (db != null) db.close(); } catch (SQLException ignored) {}
    }

    /** One-time import from the first version's files (folder/items.tsv + folder/photos/). */
    private synchronized void importOldFiles(Path dataRoot) throws Exception {
        Path tsv = dataRoot.resolve("items.tsv");
        if (!Files.exists(tsv)) return;
        int n = 0;
        db.setAutoCommit(false);
        try {
            for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
                if (line.isBlank()) continue;
                String[] f = line.split("\t", -1);
                if (f.length < 7) continue;
                Item it = new Item();
                it.id = unesc(f[0]); it.name = unesc(f[1]); it.location = unesc(f[2]);
                it.quantity = unesc(f[3]); it.notes = unesc(f[4]);
                it.hasPhoto = "1".equals(f[5]);
                it.updated = Long.parseLong(f[6]);
                if (get(it.id) == null) { insert(it); n++; }
            }
            db.commit();
        } catch (Exception e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
        Path oldPhotos = dataRoot.resolve("photos");
        if (Files.isDirectory(oldPhotos)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(oldPhotos, "*.jpg")) {
                for (Path p : ds) {
                    Path to = photos.resolve(p.getFileName().toString());
                    if (!Files.exists(to)) Files.move(p, to);
                }
            }
        }
        Files.move(tsv, dataRoot.resolve("items.tsv.imported"), StandardCopyOption.REPLACE_EXISTING);
        System.out.println("  Stash: imported " + n + " items from the old items.tsv (kept as items.tsv.imported).");
    }

    static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else b.append(c);
        }
        return b.toString();
    }

    // ---------- database ----------

    private static Item read(ResultSet r) throws SQLException {
        Item it = new Item();
        it.id = r.getString("id"); it.name = r.getString("name"); it.location = r.getString("location");
        it.quantity = r.getString("quantity"); it.notes = r.getString("notes");
        it.hasPhoto = r.getInt("has_photo") != 0; it.updated = r.getLong("updated");
        return it;
    }

    private synchronized int count() {
        try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM items")) {
            return r.next() ? r.getInt(1) : 0;
        } catch (SQLException e) { return 0; }
    }

    private synchronized List<Item> all() throws SQLException {
        List<Item> out = new ArrayList<>();
        try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT * FROM items ORDER BY updated DESC")) {
            while (r.next()) out.add(read(r));
        }
        return out;
    }

    private synchronized Item get(String id) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("SELECT * FROM items WHERE id = ?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { return r.next() ? read(r) : null; }
        }
    }

    private synchronized void insert(Item it) throws SQLException {
        try (PreparedStatement p = db.prepareStatement(
                "INSERT INTO items (id, name, location, quantity, notes, has_photo, updated) VALUES (?,?,?,?,?,?,?)")) {
            p.setString(1, it.id); p.setString(2, it.name); p.setString(3, it.location);
            p.setString(4, it.quantity); p.setString(5, it.notes);
            p.setInt(6, it.hasPhoto ? 1 : 0); p.setLong(7, it.updated);
            p.executeUpdate();
        }
    }

    private synchronized void update(Item it) throws SQLException {
        try (PreparedStatement p = db.prepareStatement(
                "UPDATE items SET name=?, location=?, quantity=?, notes=?, has_photo=?, updated=? WHERE id=?")) {
            p.setString(1, it.name); p.setString(2, it.location); p.setString(3, it.quantity);
            p.setString(4, it.notes); p.setInt(5, it.hasPhoto ? 1 : 0); p.setLong(6, it.updated);
            p.setString(7, it.id);
            p.executeUpdate();
        }
    }

    private synchronized void delete(String id) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("DELETE FROM items WHERE id = ?")) {
            p.setString(1, id);
            p.executeUpdate();
        }
    }

    // ---------- search ----------
    // Simple word matching. The phone runs the same logic so search also works offline.
    // A smarter search can later plug in here and fall back to this when it is unavailable.

    static final Set<String> STOP = Set.of(
        "where", "is", "are", "my", "the", "a", "an", "did", "i", "put", "keep", "kept",
        "do", "have", "we", "our", "any", "find", "of", "to", "what", "about", "how", "many", "much", "some");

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

    static List<String> queryTerms(String q) {
        List<String> all = words(q);
        List<String> terms = all.stream().filter(w -> !STOP.contains(w)).collect(Collectors.toList());
        return terms.isEmpty() ? all : terms;
    }

    /** Scores how well an item matches; 0 = no match. Name hits count most. */
    static int score(Item it, List<String> terms) {
        List<String> name = words(it.name), loc = words(it.location), notes = words(it.notes);
        int total = 0;
        for (String t : terms) {
            int s = 0;
            if (name.contains(t)) s = 10;
            else if (name.stream().anyMatch(w -> w.startsWith(t) || (t.length() > 3 && w.contains(t)))) s = 6;
            else if (notes.stream().anyMatch(w -> w.startsWith(t))) s = 3;
            else if (loc.stream().anyMatch(w -> w.startsWith(t))) s = 2;
            if (s == 0) return 0; // every term must match somewhere
            total += s;
        }
        return total;
    }

    List<Item> search(String q) throws SQLException {
        List<Item> all = all();
        if (q == null || q.isBlank()) return all;
        List<String> terms = queryTerms(q);
        Map<Item, Integer> scores = new HashMap<>();
        for (Item it : all) { int s = score(it, terms); if (s > 0) scores.put(it, s); }
        return scores.entrySet().stream()
            .sorted((a, b) -> !a.getValue().equals(b.getValue()) ? b.getValue() - a.getValue()
                                                                 : Long.compare(b.getKey().updated, a.getKey().updated))
            .map(Map.Entry::getKey).collect(Collectors.toList());
    }

    // ---------- HTTP ----------

    static String json(Item it) {
        return "{\"id\":" + HomeServer.js(it.id) + ",\"name\":" + HomeServer.js(it.name) + ",\"location\":" + HomeServer.js(it.location)
            + ",\"quantity\":" + HomeServer.js(it.quantity) + ",\"notes\":" + HomeServer.js(it.notes)
            // relative to the app page (/stash/), so the app can move to another path
            + ",\"photo\":" + (it.hasPhoto ? HomeServer.js("photos/" + it.id + ".jpg?v=" + it.updated) : "null")
            + ",\"updated\":" + it.updated + "}";
    }

    static String json(List<Item> list) {
        return "[" + list.stream().map(StashApp::json).collect(Collectors.joining(",")) + "]";
    }

    static String clean(String s, int max) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void savePhoto(Item it, String dataUrl) throws IOException {
        if (dataUrl == null) return;
        if (dataUrl.equals("remove")) {
            Files.deleteIfExists(photos.resolve(it.id + ".jpg"));
            it.hasPhoto = false;
            return;
        }
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:image/") || comma < 0) return;
        byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
        if (bytes.length > 8_000_000) throw new IOException("Photo too large");
        Files.write(photos.resolve(it.id + ".jpg"), bytes);
        it.hasPhoto = true;
    }

    private void handleApi(HttpExchange ex) throws Exception {
        String method = ex.getRequestMethod();
        String rest = ex.getRequestURI().getPath().substring((base + "api/items").length()); // "", "/{id}", "/{id}/delete"
        String[] parts = rest.split("/");                                                     // ["", id, action]
        String id = parts.length > 1 && !parts[1].isEmpty() ? parts[1] : null;
        String action = parts.length > 2 ? parts[2] : null;

        if (method.equals("GET") && id == null) {
            String q = HomeServer.parseForm(ex.getRequestURI().getRawQuery()).getOrDefault("q", "");
            HomeServer.sendJson(ex, 200, json(search(q)));
            return;
        }
        if (!method.equals("POST")) { HomeServer.sendJson(ex, 405, "{\"error\":\"Method not allowed\"}"); return; }

        String body;
        try (InputStream in = ex.getRequestBody()) { body = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        Map<String, String> f = HomeServer.parseForm(body);

        synchronized (this) {
            if (id == null) {                                   // add
                String name = clean(f.get("name"), 200), loc = clean(f.get("location"), 300);
                if (name.isEmpty() || loc.isEmpty()) { HomeServer.sendJson(ex, 400, "{\"error\":\"Add both what it is and where it is.\"}"); return; }
                Item it = new Item();
                it.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                it.name = name; it.location = loc;
                it.quantity = clean(f.get("quantity"), 40); it.notes = clean(f.get("notes"), 2000);
                it.updated = System.currentTimeMillis();
                savePhoto(it, f.get("photo"));
                insert(it);
                HomeServer.sendJson(ex, 201, json(it));
                return;
            }
            Item it = get(id);
            if (it == null) { HomeServer.sendJson(ex, 404, "{\"error\":\"That item no longer exists.\"}"); return; }
            if ("delete".equals(action)) {
                delete(id);
                Files.deleteIfExists(photos.resolve(id + ".jpg"));
                HomeServer.sendJson(ex, 200, "{\"ok\":true}");
                return;
            }
            // edit
            if (f.containsKey("name")) { String v = clean(f.get("name"), 200); if (!v.isEmpty()) it.name = v; }
            if (f.containsKey("location")) { String v = clean(f.get("location"), 300); if (!v.isEmpty()) it.location = v; }
            if (f.containsKey("quantity")) it.quantity = clean(f.get("quantity"), 40);
            if (f.containsKey("notes")) it.notes = clean(f.get("notes"), 2000);
            savePhoto(it, f.get("photo"));
            it.updated = System.currentTimeMillis();
            update(it);
            HomeServer.sendJson(ex, 200, json(it));
        }
    }

    private void handlePhoto(HttpExchange ex) throws IOException {
        String name = ex.getRequestURI().getPath().substring((base + "photos/").length());
        if (!name.matches("[a-f0-9]{12}\\.jpg")) { HomeServer.send(ex, 404, "text/plain", new byte[0]); return; }
        Path p = photos.resolve(name);
        if (!Files.exists(p)) { HomeServer.send(ex, 404, "text/plain", new byte[0]); return; }
        ex.getResponseHeaders().set("Content-Type", "image/jpeg");
        ex.getResponseHeaders().set("Cache-Control", "max-age=31536000");
        byte[] b = Files.readAllBytes(p);
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
        ex.close();
    }
}
