package home;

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
 *   http://your-computer:8080/          Home page with a button per app
 *   http://your-computer:8080/stash/    Stash (home inventory)
 *
 * Every folder in apps/ that has an app.properties file is an app. The folder name is its
 * address (apps/stash -> /stash/), and app.properties names the class that starts it:
 *
 *   class=stash.StashApp
 *
 * Each app keeps everything in its own folder: src/ (code), web/ (pages, icon) and data/
 * (saved data, not in git). Start with run.bat (Windows) or ./run.sh (Mac/Linux).
 * Option:  --port 9090
 */
public class HomeServer {

    /** An app hosted under /{folder name}/. */
    public interface App {
        String title();                // shown on the Home page
        String blurb();                // one line under the title
        /**
         * Set up storage and add the app's handlers under base (e.g. "/stash/").
         * appDir is the app's own folder (apps/stash): its pages are in appDir/web and it
         * should keep its saved data in appDir/data.
         */
        void start(HttpServer server, String base, Path appDir) throws Exception;
        /** One line printed at startup, e.g. "12 items saved". */
        default String status() { return ""; }
        default void stop() {}
    }

    /** An app plus the folder name it was found in. */
    record Hosted(String path, App app) {
        String title() { return app.title(); }
        String blurb() { return app.blurb(); }
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> opts = parseArgs(args);
        int port = Integer.parseInt(opts.getOrDefault("port", System.getProperty("port", "8080")));
        Path appsDir = Path.of("apps").toAbsolutePath();
        Path web = Path.of("host", "web").toAbsolutePath();

        List<Hosted> apps = findApps(appsDir);

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        for (Hosted h : apps)
            h.app().start(server, "/" + h.path() + "/", appsDir.resolve(h.path()));
        server.createContext("/", ex -> wrap(ex, e -> handleRoot(e, apps, web)));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        List<String> ips = lanAddresses();
        System.out.println();
        System.out.println("  Home server is running with " + apps.size() + (apps.size() == 1 ? " app." : " apps."));
        System.out.println("    On this computer:  http://localhost:" + port + "/");
        for (String ip : ips)
            System.out.println("    On your iPhone:    http://" + ip + ":" + port + "/   (same Wi-Fi)");
        for (Hosted h : apps) {
            String st = h.app().status();
            System.out.println("    - " + h.title() + " at /" + h.path() + "/" + (st.isEmpty() ? "" : "  (" + st + ")"));
        }
        System.out.println();
        System.out.println("  Leave this window open. Press Ctrl+C to stop.");
        System.out.println();

        CountDownLatch done = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            for (Hosted h : apps) h.app().stop();
            System.out.println("  Stopped. Everything is saved.");
            done.countDown();
        }));
        done.await();
    }

    /** Finds apps/<name>/app.properties and creates each app's class. */
    static List<Hosted> findApps(Path appsDir) throws IOException {
        List<Hosted> out = new ArrayList<>();
        if (!Files.isDirectory(appsDir)) return out;
        List<Path> dirs;
        try (var s = Files.list(appsDir)) { dirs = s.filter(Files::isDirectory).sorted().toList(); }
        for (Path dir : dirs) {
            Path props = dir.resolve("app.properties");
            String name = dir.getFileName().toString();
            if (!Files.isRegularFile(props)) continue;
            if (!name.matches("[a-z0-9-]+")) { System.err.println("  Skipping apps/" + name + ": use lowercase letters, digits or - in app folder names."); continue; }
            Properties p = new Properties();
            try (var in = Files.newBufferedReader(props)) { p.load(in); }
            String cls = p.getProperty("class", "").strip();
            try {
                App app = (App) Class.forName(cls).getDeclaredConstructor().newInstance();
                out.add(new Hosted(name, app));
            } catch (ReflectiveOperationException | ClassCastException e) {
                System.err.println("  Skipping apps/" + name + ": could not start class '" + cls + "' (" + e + ")");
            }
        }
        return out;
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

    // ---------- start page (the one icon on your phone's home screen) ----------

    /**
     * One service worker for the start page and every app, so the single home screen icon
     * keeps working offline. It saves each page as it loads (network first, saved copy when
     * the computer can't be reached) and never saves api/ or photos/ requests.
     */
    static String serviceWorker(List<Hosted> apps) {
        StringBuilder shell = new StringBuilder("'/', '/manifest.json', '/icon.png', '/bg-waves.svg', '/bg-wide.webp'");
        StringBuilder roots = new StringBuilder();
        for (Hosted app : apps) {
            String b = "/" + app.path() + "/";
            shell.append(", '").append(b).append("', '").append(b).append("icon.png'");
            roots.append(roots.length() == 0 ? "" : ", ").append("'").append(b).append("'");
        }
        return """
            const CACHE = 'home-v2';
            const SHELL = [%s];
            const APPS = [%s];
            self.addEventListener('install', e => {
              e.waitUntil(caches.open(CACHE).then(c => Promise.all(SHELL.map(u => c.add(u).catch(() => {})))));
              self.skipWaiting();
            });
            self.addEventListener('activate', e => {
              e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))));
              self.clients.claim();
            });
            self.addEventListener('fetch', e => {
              const url = new URL(e.request.url);
              if (e.request.method !== 'GET' || url.origin !== location.origin) return;
              if (/\\/(api|photos)\\//.test(url.pathname)) return;
              e.respondWith(fetch(e.request).then(r => {
                if (r.ok && r.type === 'basic') { const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); }
                return r;
              }).catch(async () => {
                const hit = await caches.match(e.request, { ignoreSearch: true });
                if (hit) return hit;
                if (e.request.mode === 'navigate') {
                  const app = APPS.find(a => url.pathname.startsWith(a));
                  return (app && await caches.match(app)) || caches.match('/');
                }
                return Response.error();
              }));
            });
            """.formatted(shell, roots);
    }

    static void handleRoot(HttpExchange ex, List<Hosted> apps, Path web) throws IOException {
        String path = ex.getRequestURI().getPath();
        for (Hosted app : apps) {
            if (path.equals("/" + app.path())) { redirect(ex, "/" + app.path() + "/"); return; }
        }
        if (path.equals("/index.html")) { redirect(ex, "/"); return; }
        if (path.equals("/sw.js")) { send(ex, 200, "text/javascript; charset=utf-8", serviceWorker(apps).getBytes(StandardCharsets.UTF_8)); return; }
        if (path.matches("/[a-z-]+\\.(json|png|svg|webp)")) { serveStatic(ex, "/", web); return; }
        if (!path.equals("/")) { send(ex, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8)); return; }

        StringBuilder list = new StringBuilder();
        for (Hosted app : apps)
            list.append("<a class=\"app\" href=\"/").append(app.path()).append("/\"><img src=\"/").append(app.path())
                .append("/icon.png\" alt=\"\"><span><b>").append(html(app.title())).append("</b><small>")
                .append(html(app.blurb())).append("</small></span></a>");
        String page = """
            <!doctype html><html lang="en"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
            <title>Home apps</title>
            <meta name="apple-mobile-web-app-capable" content="yes">
            <meta name="mobile-web-app-capable" content="yes">
            <meta name="apple-mobile-web-app-title" content="Home">
            <meta name="theme-color" content="#eef1f4">
            <link rel="apple-touch-icon" href="/icon.png">
            <link rel="manifest" href="/manifest.json">
            <style>
              /* Phone: ocean waves. Computer (wide screen): the pink mountain scene. */
              :root { color-scheme: light; --ink:#10283a; --muted:#4b6070; }
              * { box-sizing: border-box; }
              html { min-height:100%%; background:#7fd8ee; }
              body { margin:0; min-height:100vh; min-height:100dvh; color:var(--ink);
                     font:17px/1.4 -apple-system, system-ui, sans-serif;
                     background: url(/bg-waves.svg) bottom / 100%% 42%% no-repeat, linear-gradient(#bdf0ff, #7fd8ee); }
              @media (min-width: 760px) {
                html { background:#f2d6d2; }
                body { background: url(/bg-wide.webp) center bottom / cover no-repeat fixed, #f2d6d2; }
              }
              main { max-width:520px; margin:0 auto; padding:calc(24px + env(safe-area-inset-top)) 16px 32px; }
              h1 { font-size:28px; letter-spacing:-0.02em; margin:0 0 20px; }
              .app { display:flex; align-items:center; gap:14px; background:rgba(255,255,255,.88);
                     -webkit-backdrop-filter:blur(10px); backdrop-filter:blur(10px); box-shadow:0 2px 10px rgba(16,40,58,.10); color:inherit; text-decoration:none;
                     padding:14px 16px; border-radius:16px; margin-bottom:12px; }
              .app:active { opacity:.7; }
              .app img { width:56px; height:56px; border-radius:13px; flex:none; }
              .app b { display:block; font-size:19px; }
              .app small { display:block; color:var(--muted); font-size:15px; margin-top:2px; }
            </style>
            <script>if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});</script>
            </head><body><main><h1>Home apps</h1>%s</main></body></html>
            """.formatted(list);
        send(ex, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- shared helpers for apps ----------

    public interface IOHandler { void handle(HttpExchange ex) throws Exception; }

    public static void wrap(HttpExchange ex, IOHandler h) {
        try { h.handle(ex); }
        catch (Exception e) {
            System.err.println("Error on " + ex.getRequestURI() + ": " + e);
            try { sendJson(ex, 500, "{\"error\":" + js("Something went wrong: " + e.getMessage()) + "}"); } catch (IOException ignored) {}
        }
    }

    public static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        if (!ex.getResponseHeaders().containsKey("Cache-Control"))
            ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        ex.close();
    }

    public static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        send(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    public static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        send(ex, 302, "text/plain", new byte[0]);
    }

    static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8",
        "css", "text/css; charset=utf-8", "png", "image/png", "svg", "image/svg+xml",
        "json", "application/manifest+json", "jpg", "image/jpeg", "webp", "image/webp");

    /** Serves a file from webDir for a path under base ("/stash/" serves index.html). */
    public static void serveStatic(HttpExchange ex, String base, Path webDir) throws IOException {
        String rel = ex.getRequestURI().getPath().substring(base.length());
        if (rel.isEmpty()) rel = "index.html";
        Path p = webDir.resolve(rel).normalize();
        if (!p.startsWith(webDir) || !Files.isRegularFile(p)) { send(ex, 404, "text/plain", "Not found".getBytes()); return; }
        String ext = p.getFileName().toString().replaceAll("^.*\\.", "");
        send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), Files.readAllBytes(p));
    }

    public static Map<String, String> parseForm(String body) {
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
    public static String js(String s) {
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

    public static String html(String s) {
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
