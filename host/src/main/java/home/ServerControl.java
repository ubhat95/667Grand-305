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
 * Lets launch.bat check on and stop a running server.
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
        ProcessHandle.current().info().startInstant().ifPresent(t -> p.setProperty("started", t.toString()));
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
        Thread halt = new Thread(() -> {               // if saving ever takes too long, end anyway
            try { Thread.sleep(8_000); } catch (InterruptedException e) { return; }
            Runtime.getRuntime().halt(0);
        });
        halt.setDaemon(true);
        halt.start();
        new Thread(() -> System.exit(0)).start();     // runs the shutdown hooks, which save and close
    }

    // ---------- from launch.bat ----------

    /** The port of the server running from this folder, if one is. */
    static Optional<Integer> runningPort() {
        Properties p = readState();
        if (p == null) return Optional.empty();
        int port = Integer.parseInt(p.getProperty("port"));
        return ping(port) ? Optional.of(port) : Optional.empty();
    }

    /**
     * Stops the running server. Returns false if none was running. Never waits more than
     * about 10 seconds: a server that does not answer is ended, and a stale state file
     * (left by a server that crashed) is removed without touching other programs.
     */
    static boolean stopRunning() throws Exception {
        Properties p = readState();
        if (p == null) return false;
        Optional<ProcessHandle> proc = ourProcess(p);
        if (proc.isEmpty()) {                       // the server is already gone
            Files.deleteIfExists(STATE);
            return false;
        }
        int port = Integer.parseInt(p.getProperty("port"));
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/_server/stop"))
                .header("X-Token", p.getProperty("token"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(3)).build();
            client().send(req, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            // Not answering: fall through and end the process.
        }
        ProcessHandle h = proc.get();
        try { h.onExit().get(5, java.util.concurrent.TimeUnit.SECONDS); }
        catch (java.util.concurrent.TimeoutException e) {
            h.destroyForcibly();
            try { h.onExit().get(2, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception ignored) {}
        }
        Files.deleteIfExists(STATE);
        return true;
    }

    /** The recorded server process, only if it is still the same process (ids get reused). */
    private static Optional<ProcessHandle> ourProcess(Properties p) {
        try {
            Optional<ProcessHandle> h = ProcessHandle.of(Long.parseLong(p.getProperty("pid")));
            if (h.isEmpty() || !h.get().isAlive()) return Optional.empty();
            String started = p.getProperty("started");
            Optional<java.time.Instant> actual = h.get().info().startInstant();
            if (started != null && actual.isPresent() && !actual.get().toString().equals(started)) return Optional.empty();
            return h;
        } catch (RuntimeException e) {
            return Optional.empty();
        }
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
