package stash;

import com.sun.net.httpserver.HttpServer;
import home.App;
import home.Http;

import java.nio.file.Path;
import java.sql.SQLException;

/**
 * Stash: remember what you have and where it is.
 *
 * <p>Saved data: {@code apps/stash/data/db/stash.db} (items) and {@code apps/stash/data/photos/}.
 * Web files: {@code src/main/resources/stash/static/}.
 */
public final class StashApp implements App {

    private ItemStore items;

    @Override public String id() { return "stash"; }
    @Override public String title() { return "Stash"; }
    @Override public String blurb() { return "What you have and where it is"; }

    @Override
    public void start(HttpServer server, String base, Path dataDir) throws Exception {
        DataMigration migration = new DataMigration(dataDir);
        migration.moveDatabase();
        items = new ItemStore(dataDir.resolve("db").resolve("stash.db"));
        PhotoStore photos = new PhotoStore(dataDir.resolve("photos"));
        migration.importTextFiles(items);

        StashApi api = new StashApi(base, items, photos);
        server.createContext(base + "api/items", ex -> Http.handle(ex, api::handleItems));
        server.createContext(base + "photos/", ex -> Http.handle(ex, api::handlePhoto));
        server.createContext(base, ex -> Http.handle(ex, e -> Http.serveStatic(e, base, StashApp.class, "/stash/static/")));
    }

    @Override
    public String status() {
        try {
            int n = items.count();
            return n == 1 ? "1 item saved" : n + " items saved";
        } catch (SQLException e) {
            return "";
        }
    }

    @Override
    public void stop() {
        if (items != null) items.close();
    }
}
