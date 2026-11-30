import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

/**
 * One small web server on your home computer that hosts several apps, each at its own path:
 *
 *   http://your-computer:8080/          list of apps
 *   http://your-computer:8080/stash/    Stash (home inventory)
 *
 * To add another app: write a class that implements {@link App} (see StashApp), put its web
 * files in web/<path>/, and add it to the APPS list in main().
 *
 * Start with run.bat (Windows) or ./run.sh (Mac/Linux).
 * Options:  --port 9090   --data C:\somewhere\data
 */
public class HomeServer {

    /** An app hosted under /{path}/. */
    interface App {
        String path();                 // URL path and folder name, e.g. "stash"
        String title();                // shown on the start page
        String blurb();                // one line under the title
        /** Set up storage and add the app's handlers. base is "/stash/". */
        void start(HttpServer server, String base, Path dataDir, Path webDir) throws Exception;
        /** One line printed at startup, e.g. "12 items saved". */
        default String status() { return ""; }
        default void stop() {}
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> opts = parseArgs(args);
        int port = Integer.parseInt(opts.getOrDefault("port", System.getProperty("port", "8080")));
        Path data = Path.of(opts.getOrDefault("data", System.getProperty("dataDir", "data"))).toAbsolutePath();
        Path web = Path.of(opts.getOrDefault("web", System.getProperty("webDir", "web"))).toAbsolutePath();

        List<App> apps = List.of(
            new StashApp()
            // , new SomeOtherApp()
        );

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        for (App app : apps)
            app.start(server, "/" + app.path() + "/", data, web.resolve(app.path()));
        server.createContext("/", ex -> wrap(ex, e -> handleRoot(e, apps)));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        List<String> ips = lanAddresses();
        System.out.println();
        System.out.println("  Home server is running.  Data folder: " + data);
        for (App app : apps) {
            System.out.println();
            System.out.println("  " + app.title() + (app.status().isEmpty() ? "" : "  (" + app.status() + ")"));
            System.out.println("    On this computer:  http://localhost:" + port + "/" + app.path() + "/");
            for (String ip : ips)
                System.out.println("    On your iPhone:    http://" + ip + ":" + port + "/" + app.path() + "/   (same Wi-Fi)");
        }
        System.out.println();
        System.out.println("  Leave this window open. Press Ctrl+C to stop.");
        System.out.println();

        CountDownLatch done = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            for (App app : apps) app.stop();
            System.out.println("  Stopped. Everything is saved.");
            done.countDown();
        }));
        done.await();
    }

    static Map<String, String> parseArgs(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) continue;
            a = a.substring(2);
            int eq = a.indexOf('=');
            if (eq >= 0) m.put(a.substring(0, eq), a.substring(eq + 1));
            else if (i + 1 < args.length) m.put(a, args[++i]);
        }
        return m;
    }

    // ---------- start page ----------

    /** A tiny script that removes the old app (which lived at "/") from phones that installed it. */
    static final String RETIRE_OLD_SW =
        "self.addEventListener('install', () => self.skipWaiting());\n" +
        "self.addEventListener('activate', e => e.waitUntil(" +
        "caches.keys().then(ks => Promise.all(ks.map(k => caches.delete(k))))" +
        ".then(() => self.registration.unregister())));\n";

    static void handleRoot(HttpExchange ex, List<App> apps) throws IOException {
        String path = ex.getRequestURI().getPath();
        for (App app : apps) {
            if (path.equals("/" + app.path())) { redirect(ex, "/" + app.path() + "/"); return; }
        }
        // Old phone bookmarks from before apps had their own paths.
        if (path.equals("/index.html")) { redirect(ex, "/stash/"); return; }
        if (path.equals("/sw.js")) { send(ex, 200, "text/javascript; charset=utf-8", RETIRE_OLD_SW.getBytes(StandardCharsets.UTF_8)); return; }
        if (!path.equals("/")) { send(ex, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8)); return; }

        StringBuilder list = new StringBuilder();
        for (App app : apps)
            list.append("<a href=\"/").append(app.path()).append("/\"><b>").append(html(app.title()))
                .append("</b><span>").append(html(app.blurb())).append("</span></a>");
        String page = """
            <!doctype html><html lang="en"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Home apps</title>
            <style>
              :root { color-scheme: light dark; --bg:#eef1f4; --card:#fff; --ink:#1d2329; --muted:#5d6872; }
              @media (prefers-color-scheme: dark) { :root { --bg:#14181c; --card:#20262c; --ink:#e8ecef; --muted:#9aa5ae; } }
              body { margin:0; background:var(--bg); color:var(--ink); font:17px/1.4 -apple-system, system-ui, sans-serif; }
              main { max-width:520px; margin:0 auto; padding:32px 16px; }
              h1 { font-size:28px; margin:0 0 20px; }
              a { display:block; background:var(--card); color:inherit; text-decoration:none; padding:16px 18px;
                  border-radius:14px; margin-bottom:12px; }
              a span { display:block; color:var(--muted); font-size:15px; margin-top:2px; }
            </style>
            <script>if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});</script>
            </head><body><main><h1>Home apps</h1>%s</main></body></html>
            """.formatted(list);
        send(ex, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- shared helpers for apps ----------

    interface IOHandler { void handle(HttpExchange ex) throws Exception; }

    static void wrap(HttpExchange ex, IOHandler h) {
        try { h.handle(ex); }
        catch (Exception e) {
            System.err.println("Error on " + ex.getRequestURI() + ": " + e);
            try { sendJson(ex, 500, "{\"error\":" + js("Something went wrong: " + e.getMessage()) + "}"); } catch (IOException ignored) {}
        }
    }

    static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        if (!ex.getResponseHeaders().containsKey("Cache-Control"))
            ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        ex.close();
    }

    static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        send(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        send(ex, 302, "text/plain", new byte[0]);
    }

    static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8",
        "css", "text/css; charset=utf-8", "png", "image/png", "svg", "image/svg+xml",
        "json", "application/manifest+json", "jpg", "image/jpeg");

    /** Serves a file from webDir for a path under base ("/stash/" serves index.html). */
    static void serveStatic(HttpExchange ex, String base, Path webDir) throws IOException {
        String rel = ex.getRequestURI().getPath().substring(base.length());
        if (rel.isEmpty()) rel = "index.html";
        Path p = webDir.resolve(rel).normalize();
        if (!p.startsWith(webDir) || !Files.isRegularFile(p)) { send(ex, 404, "text/plain", "Not found".getBytes()); return; }
        String ext = p.getFileName().toString().replaceAll("^.*\\.", "");
        send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), Files.readAllBytes(p));
    }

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

    /** A JSON string literal. */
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

    static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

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
}
