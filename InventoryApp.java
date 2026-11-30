import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Home Inventory: remember what you have and where it is.
 *
 * Run:   java InventoryApp.java          (needs Java 17 or newer, nothing else)
 * Then open the address it prints on your iPhone (same Wi-Fi), and use
 * Share > Add to Home Screen so it opens like an app.
 *
 * Data lives next to this file: data/items.tsv and data/photos/.
 */
public class InventoryApp {

    static final int PORT = Integer.parseInt(System.getProperty("port", "8080"));
    static final Path BASE = Path.of(System.getProperty("dataDir", "data")).toAbsolutePath();
    static final Path ITEMS_FILE = BASE.resolve("items.tsv");
    static final Path PHOTOS = BASE.resolve("photos");
    static final Path WEB = Path.of(System.getProperty("webDir", "web")).toAbsolutePath();

    // ---------- model ----------

    static final class Item {
        String id, name, location, quantity, notes;
        boolean hasPhoto;
        long updated;
    }

    static final Map<String, Item> items = new LinkedHashMap<>();

    // ---------- storage (tab separated, one item per line) ----------

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "");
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

    static synchronized void load() throws IOException {
        Files.createDirectories(PHOTOS);
        if (!Files.exists(ITEMS_FILE)) return;
        for (String line : Files.readAllLines(ITEMS_FILE, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 7) continue;
            Item it = new Item();
            it.id = unesc(f[0]); it.name = unesc(f[1]); it.location = unesc(f[2]);
            it.quantity = unesc(f[3]); it.notes = unesc(f[4]);
            it.hasPhoto = "1".equals(f[5]);
            it.updated = Long.parseLong(f[6]);
            items.put(it.id, it);
        }
    }

    static synchronized void save() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Item it : items.values()) {
            sb.append(esc(it.id)).append('\t').append(esc(it.name)).append('\t')
              .append(esc(it.location)).append('\t').append(esc(it.quantity)).append('\t')
              .append(esc(it.notes)).append('\t').append(it.hasPhoto ? "1" : "0").append('\t')
              .append(it.updated).append('\n');
        }
        Path tmp = BASE.resolve("items.tsv.tmp");
        Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
        Files.move(tmp, ITEMS_FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    // ---------- search ----------

    static final Set<String> STOP = Set.of(
        "where", "is", "are", "my", "the", "a", "an", "did", "i", "put", "keep", "kept",
        "do", "have", "we", "our", "any", "find", "of", "to", "what", "about", "how", "many", "much", "some");

    static String stem(String w) {
        if (w.length() > 4 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 3 && w.endsWith("es") && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("sses")))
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
            else if (notes.contains(t) || notes.stream().anyMatch(w -> w.startsWith(t))) s = 3;
            else if (loc.contains(t) || loc.stream().anyMatch(w -> w.startsWith(t))) s = 2;
            if (s == 0) return 0; // every term must match somewhere
            total += s;
        }
        return total;
    }

    static synchronized List<Item> search(String q) {
        List<Item> all = new ArrayList<>(items.values());
        if (q == null || q.isBlank()) {
            all.sort((a, b) -> Long.compare(b.updated, a.updated));
            return all;
        }
        List<String> terms = queryTerms(q);
        Map<Item, Integer> scores = new HashMap<>();
        for (Item it : all) { int s = score(it, terms); if (s > 0) scores.put(it, s); }
        return scores.entrySet().stream()
            .sorted((a, b) -> b.getValue() != a.getValue().intValue() ? b.getValue() - a.getValue()
                                                        : Long.compare(b.getKey().updated, a.getKey().updated))
            .map(Map.Entry::getKey).collect(Collectors.toList());
    }

    // ---------- JSON out ----------

    static String js(String s) {
        if (s == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                case '<' -> b.append("\\u003c");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    static String json(Item it) {
        return "{\"id\":" + js(it.id) + ",\"name\":" + js(it.name) + ",\"location\":" + js(it.location)
            + ",\"quantity\":" + js(it.quantity) + ",\"notes\":" + js(it.notes)
            + ",\"photo\":" + (it.hasPhoto ? js("/photos/" + it.id + ".jpg?v=" + it.updated) : "null")
            + ",\"updated\":" + it.updated + "}";
    }

    static String json(List<Item> list) {
        return "[" + list.stream().map(InventoryApp::json).collect(Collectors.joining(",")) + "]";
    }

    // ---------- HTTP ----------

    static Map<String, String> parseForm(String body) {
        Map<String, String> m = new HashMap<>();
        if (body == null || body.isEmpty()) return m;
        for (String pair : body.split("&")) {
            int i = pair.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? pair : pair.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
            m.put(k, v);
        }
        return m;
    }

    static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        ex.close();
    }

    static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        send(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    static String clean(String s, int max) {
        if (s == null) return "";
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    static void savePhoto(Item it, String dataUrl) throws IOException {
        if (dataUrl == null) return;
        if (dataUrl.equals("remove")) {
            Files.deleteIfExists(PHOTOS.resolve(it.id + ".jpg"));
            it.hasPhoto = false;
            return;
        }
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:image/") || comma < 0) return;
        byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
        if (bytes.length > 8_000_000) throw new IOException("Photo too large");
        Files.write(PHOTOS.resolve(it.id + ".jpg"), bytes);
        it.hasPhoto = true;
    }

    static void handleApi(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();          // /api/items or /api/items/{id}[/delete]
        String[] parts = path.split("/");                     // ["", "api", "items", id, action]
        String id = parts.length > 3 ? parts[3] : null;
        String action = parts.length > 4 ? parts[4] : null;

        if (method.equals("GET") && id == null) {
            String rawQ = ex.getRequestURI().getRawQuery();
            String q = parseForm(rawQ).getOrDefault("q", "");
            sendJson(ex, 200, json(search(q)));
            return;
        }
        if (!method.equals("POST")) { sendJson(ex, 405, "{\"error\":\"Method not allowed\"}"); return; }

        String body;
        try (InputStream in = ex.getRequestBody()) { body = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        Map<String, String> f = parseForm(body);

        synchronized (InventoryApp.class) {
            if (id == null) {                                   // create
                String name = clean(f.get("name"), 200), loc = clean(f.get("location"), 300);
                if (name.isEmpty() || loc.isEmpty()) { sendJson(ex, 400, "{\"error\":\"Add both what it is and where it is.\"}"); return; }
                Item it = new Item();
                it.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                it.name = name; it.location = loc;
                it.quantity = clean(f.get("quantity"), 40); it.notes = clean(f.get("notes"), 2000);
                it.updated = System.currentTimeMillis();
                savePhoto(it, f.get("photo"));
                items.put(it.id, it);
                save();
                sendJson(ex, 201, json(it));
                return;
            }
            Item it = items.get(id);
            if (it == null) { sendJson(ex, 404, "{\"error\":\"That item no longer exists.\"}"); return; }
            if ("delete".equals(action)) {
                items.remove(id);
                Files.deleteIfExists(PHOTOS.resolve(id + ".jpg"));
                save();
                sendJson(ex, 200, "{\"ok\":true}");
                return;
            }
            // update
            if (f.containsKey("name")) { String v = clean(f.get("name"), 200); if (!v.isEmpty()) it.name = v; }
            if (f.containsKey("location")) { String v = clean(f.get("location"), 300); if (!v.isEmpty()) it.location = v; }
            if (f.containsKey("quantity")) it.quantity = clean(f.get("quantity"), 40);
            if (f.containsKey("notes")) it.notes = clean(f.get("notes"), 2000);
            savePhoto(it, f.get("photo"));
            it.updated = System.currentTimeMillis();
            save();
            sendJson(ex, 200, json(it));
        }
    }

    static void handlePhoto(HttpExchange ex) throws IOException {
        String name = ex.getRequestURI().getPath().substring("/photos/".length());
        if (!name.matches("[a-f0-9]{12}\\.jpg")) { send(ex, 404, "text/plain", new byte[0]); return; }
        Path p = PHOTOS.resolve(name);
        if (!Files.exists(p)) { send(ex, 404, "text/plain", new byte[0]); return; }
        ex.getResponseHeaders().set("Content-Type", "image/jpeg");
        ex.getResponseHeaders().set("Cache-Control", "max-age=31536000");
        byte[] b = Files.readAllBytes(p);
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
        ex.close();
    }

    static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8",
        "css", "text/css; charset=utf-8", "png", "image/png", "svg", "image/svg+xml",
        "json", "application/manifest+json");

    static void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";
        Path p = WEB.resolve(path.substring(1)).normalize();
        if (!p.startsWith(WEB) || !Files.isRegularFile(p)) { send(ex, 404, "text/plain", "Not found".getBytes()); return; }
        String ext = p.getFileName().toString().replaceAll("^.*\\.", "");
        send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), Files.readAllBytes(p));
    }

    static void wrap(HttpExchange ex, IOHandler h) {
        try { h.handle(ex); }
        catch (Exception e) {
            System.err.println("Error on " + ex.getRequestURI() + ": " + e);
            try { sendJson(ex, 500, "{\"error\":" + js("Something went wrong: " + e.getMessage()) + "}"); } catch (IOException ignored) {}
        }
    }

    interface IOHandler { void handle(HttpExchange ex) throws Exception; }

    static List<String> lanAddresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address) out.add(a.getHostAddress());
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static void main(String[] args) throws Exception {
        load();
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", PORT), 0);
        server.createContext("/api/items", ex -> wrap(ex, InventoryApp::handleApi));
        server.createContext("/photos/", ex -> wrap(ex, InventoryApp::handlePhoto));
        server.createContext("/", ex -> wrap(ex, InventoryApp::handleStatic));
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();

        System.out.println();
        System.out.println("  Home Inventory is running. " + items.size() + " items saved.");
        System.out.println("  On this computer:  http://localhost:" + PORT);
        for (String ip : lanAddresses())
            System.out.println("  On your iPhone:    http://" + ip + ":" + PORT + "   (same Wi-Fi)");
        System.out.println("  Data folder:       " + BASE);
        System.out.println("  Press Ctrl+C to stop.");
        System.out.println();

        // Keep the program running until Ctrl+C. Some Java versions end the program
        // as soon as main() returns when started with "java InventoryApp.java".
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            System.out.println("  Stopped. Your items are saved.");
        }));
        new java.util.concurrent.CountDownLatch(1).await();
    }
}
