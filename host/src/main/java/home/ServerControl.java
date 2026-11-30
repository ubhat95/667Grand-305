package home;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * Lets start.bat / stop.bat check on and stop a running server.
 *
 * <p>While running, the server writes {@code target/server.properties} (port, process id and a
 * random token). {@code --stop} sends that token to {@code /_server/stop}, which only answers
 * requests from this computer, so the server shuts down cleanly and saves everything.
 */
final class ServerControl {

    static final Path STATE = Path.of("target", "server.properties");

    private ServerControl() {}

    // ---------- inside the running server ----------

    /** Adds /_server/ping and /_server/stop and records how to reach this server. */
    static void install(HttpServer server, int port) throws IOException {
        String token = UUID.randomUUID().toString();
        server.createContext("/_server/ping", ex -> Http.handle(ex, e -> Http.sendText(e, 200, "ok")));
        server.createContext("/_server/stop", ex -> Http.handle(ex, e -> stop(e, token)));

        Properties p = new Properties();
        p.setProperty("port", String.valueOf(port));
        p.setProperty("pid", String.valueOf(ProcessHandle.current().pid()));
        p.setProperty("token", token);
        Files.createDirectories(STATE.getParent());
        try (Writer w = Files.newBufferedWriter(STATE)) { p.store(w, "Running home server. Deleted when it stops."); }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { Files.deleteIfExists(STATE); } catch (IOException ignored) {}
        }));
    }

    private static void stop(HttpExchange ex, String token) throws IOException {
        InetAddress from = ex.getRemoteAddress().getAddress();
        if (!from.isLoopbackAddress() || !ex.getRequestMethod().equals("POST")
                || !token.equals(ex.getRequestHeaders().getFirst("X-Token"))) {
            Http.sendText(ex, 403, "Forbidden");
            return;
        }
        Http.sendText(ex, 200, "Stopping");
        new Thread(() -> System.exit(0)).start();   // runs the shutdown hooks, which save and close
    }

    // ---------- from start.bat / stop.bat ----------

    /** The port of the server running from this folder, if one is. */
    static Optional<Integer> runningPort() {
        Properties p = readState();
        if (p == null) return Optional.empty();
        int port = Integer.parseInt(p.getProperty("port"));
        return ping(port) ? Optional.of(port) : Optional.empty();
    }

    /** Stops the running server. Returns false if none was running. */
    static boolean stopRunning() throws Exception {
        Properties p = readState();
        if (p == null) return false;
        int port = Integer.parseInt(p.getProperty("port"));
        long pid = Long.parseLong(p.getProperty("pid"));
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/_server/stop"))
                .header("X-Token", p.getProperty("token"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(5)).build();
            client().send(req, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            // Not answering: fall through and make sure the process is gone.
        }
        Optional<ProcessHandle> proc = ProcessHandle.of(pid);
        for (int i = 0; i < 50 && proc.map(ProcessHandle::isAlive).orElse(false); i++) Thread.sleep(200);
        if (proc.map(ProcessHandle::isAlive).orElse(false)) proc.get().destroy();
        Files.deleteIfExists(STATE);
        return proc.isPresent();
    }

    private static Properties readState() {
        if (!Files.isRegularFile(STATE)) return null;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(STATE)) { p.load(r); return p; }
        catch (IOException | RuntimeException e) { return null; }
    }

    private static boolean ping(int port) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/_server/ping"))
                .timeout(Duration.ofSeconds(2)).build();
            return client().send(req, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(2)).build();
    }
}
