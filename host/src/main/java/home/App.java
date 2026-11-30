package home;

import com.sun.net.httpserver.HttpServer;

import java.nio.file.Path;

/**
 * An app hosted by {@link HomeServer} at {@code /<id>/}.
 *
 * <p>Register an implementation in {@code src/main/resources/META-INF/services/home.App}
 * and the server finds it at start-up. See STRUCTURE.md for the folder rules.
 */
public interface App {

    /** Lowercase id: the URL path, the Java package and the folder name under apps/. */
    String id();

    /** Name shown on the Home page. */
    String title();

    /** One line shown under the title on the Home page. */
    String blurb();

    /**
     * Sets up storage and registers the app's HTTP handlers under {@code base} (e.g. "/stash/").
     *
     * @param dataDir the app's own data folder, {@code apps/<id>/data}; keep databases in
     *                {@code db/} and uploaded files in {@code photos/} or {@code files/}
     */
    void start(HttpServer server, String base, Path dataDir) throws Exception;

    /** A short status line printed at start-up, e.g. "12 items saved". */
    default String status() { return ""; }

    /** Called once when the server stops. */
    default void stop() {}
}
