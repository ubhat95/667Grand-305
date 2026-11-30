package home;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

/**
 * One small web server on the home computer that hosts several apps:
 *
 * <pre>
 *   http://your-computer:8080/          Home page with a button per app
 *   http://your-computer:8080/stash/    Stash (home inventory)
 * </pre>
 *
 * Apps are found through {@link ServiceLoader} (see {@link App}). Each app keeps its saved
 * data in {@code apps/<id>/data}. Start with launch.bat; close its window to stop.
 * Options: {@code --port 9090}, {@code --status}, {@code --stop}.
 */
public final class HomeServer {

    private static final String STATIC = "/home/static/";

    public static void main(String[] args) throws Exception {
        List<String> flags = List.of(args);
        for (int i = 0; i < args.length; i++) {
            String f = args[i];
            if (f.equals("--port")) { i++; continue; }
            if (f.startsWith("--port=") || f.equals("--stop") || f.equals("--status")) continue;
            System.out.println("  Unknown option: " + f + "   (options: --port 9090, --status, --stop)");
            System.exit(2);
        }
        if (flags.contains("--stop") || flags.contains("--status")) {
            // Safety net for launch.bat: these quick checks never keep the window waiting.
            Thread guard = new Thread(() -> {
                try { Thread.sleep(15_000); } catch (InterruptedException e) { return; }
                System.out.println("  Gave up waiting for the old server.");
                Runtime.getRuntime().halt(2);
            });
            guard.setDaemon(true);
            guard.start();
        }
        if (flags.contains("--stop")) {
            System.out.println(ServerControl.stopRunning() ? "  Stopped the running home server." : "  No home server was running.");
            System.exit(0);
        }
        Optional<Integer> running = ServerControl.runningPort();
        if (flags.contains("--status")) {
            if (running.isPresent()) printAddresses(running.get());
            else System.out.println("  Home server is not running.");
            System.exit(running.isPresent() ? 0 : 1);
        }
        if (running.isPresent()) {
            System.out.println("  Home server is already running.");
            printAddresses(running.get());
            return;
        }

        int port = Integer.parseInt(option(args, "port", "8080"));
        Path appsDir = Path.of("apps").toAbsolutePath();
        List<App> apps = findApps();

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        for (App app : apps)
            app.start(server, "/" + app.id() + "/", appsDir.resolve(app.id()).resolve("data"));
        server.createContext("/", ex -> Http.handle(ex, e -> handleRoot(e, apps)));
        ServerControl.install(server, port);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        printBanner(port, apps);

        CountDownLatch done = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            for (App app : apps) app.stop();
            System.out.println("  Stopped. Everything is saved.");
            done.countDown();
        }));
        done.await();
    }

    static List<App> findApps() {
        List<App> apps = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (App app : ServiceLoader.load(App.class)) {
            if (!app.id().matches("[a-z][a-z0-9-]*")) {
                System.err.println("  Skipping " + app.getClass().getName() + ": id must be lowercase letters, digits or -.");
            } else if (!ids.add(app.id())) {
                System.err.println("  Skipping " + app.getClass().getName() + ": another app already uses id " + app.id() + ".");
            } else {
                apps.add(app);
            }
        }
        apps.sort(Comparator.comparing(App::title));
        return apps;
    }

    // ---------- Home page ----------

    static void handleRoot(HttpExchange ex, List<App> apps) throws IOException {
        String path = ex.getRequestURI().getPath();
        for (App app : apps)
            if (path.equals("/" + app.id())) { Http.redirect(ex, "/" + app.id() + "/"); return; }
        if (path.equals("/") || path.equals("/index.html")) { sendHomePage(ex, apps); return; }
        Http.serveStatic(ex, "/", HomeServer.class, STATIC);
    }

    /** Sends static/index.html with a button for each app where it says &lt;!-- APPS --&gt;. */
    static void sendHomePage(HttpExchange ex, List<App> apps) throws IOException {
        StringBuilder buttons = new StringBuilder();
        for (App app : apps) {
            String base = "/" + app.id() + "/";
            buttons.append("\n  <a class=\"app\" href=\"").append(base).append("\">")
                   .append("<img src=\"").append(base).append("images/icon.png\" alt=\"\">")
                   .append("<span><b>").append(Http.html(app.title())).append("</b>")
                   .append("<small>").append(Http.html(app.blurb())).append("</small></span></a>");
        }
        String page = new String(Http.resource(HomeServer.class, STATIC + "index.html"), StandardCharsets.UTF_8)
            .replace("<!-- APPS -->", buttons.toString().strip());
        Http.send(ex, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- start-up ----------

    static String option(String[] args, String name, String fallback) {
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--" + name) && i + 1 < args.length) return args[i + 1];
            if (args[i].startsWith("--" + name + "=")) return args[i].substring(name.length() + 3);
        }
        return System.getProperty(name, fallback);
    }

    static void printAddresses(int port) {
        System.out.println("    On this computer:  http://localhost:" + port + "/");
        for (String ip : lanAddresses())
            System.out.println("    On your iPhone:    http://" + ip + ":" + port + "/   (same Wi-Fi)");
    }

    static void printBanner(int port, List<App> apps) {
        System.out.println();
        System.out.println("  Home server is running with " + apps.size() + (apps.size() == 1 ? " app." : " apps."));
        printAddresses(port);
        for (App app : apps) {
            String st = app.status();
            System.out.println("    - " + app.title() + " at /" + app.id() + "/" + (st.isEmpty() ? "" : "  (" + st + ")"));
        }
        System.out.println();
        System.out.println("  Leave this window open (you can minimize it). To stop: close this window.");
        System.out.println();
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
