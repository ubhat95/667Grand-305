package stash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StorageTest {

    @TempDir Path repo;

    Path dataDir() { return repo.resolve("apps").resolve("stash").resolve("data"); }

    @Test void storesUpdatesAndDeletesItems() throws Exception {
        try (ItemStore store = new ItemStore(dataDir().resolve("db").resolve("stash.db"))) {
            Item it = SearchTest.item("Passport", "Desk drawer", "", 1);
            store.insert(it);
            it.location = "Safe";
            store.update(it);
            assertEquals("Safe", store.get(it.id).location);
            assertEquals(1, store.count());
            store.delete(it.id);
            assertNull(store.get(it.id));
        }
    }

    @Test void importsFirstVersionTextFile() throws Exception {
        Path old = repo.resolve("data");
        Files.createDirectories(old.resolve("photos"));
        Files.writeString(old.resolve("items.tsv"),
            "aaaaaaaaaaaa\tPassport\tDesk drawer\t1\tblue\\tcover\t1\t100\n"
          + "bbbbbbbbbbbb\tAA batteries\tKitchen\t8\t\t0\t200\n");
        Files.writeString(old.resolve("photos").resolve("aaaaaaaaaaaa.jpg"), "jpg");

        DataMigration m = new DataMigration(dataDir());
        m.moveDatabase();
        try (ItemStore store = new ItemStore(dataDir().resolve("db").resolve("stash.db"))) {
            m.importTextFiles(store);
            assertEquals(2, store.count());
            assertEquals("blue\tcover", store.get("aaaaaaaaaaaa").notes);
            assertEquals("Unsorted", store.get("aaaaaaaaaaaa").room);      // "Desk drawer" names no room
            assertEquals("Kitchen", store.get("bbbbbbbbbbbb").room);
        }
        assertTrue(Files.exists(dataDir().resolve("photos").resolve("aaaaaaaaaaaa.jpg")));
        assertTrue(Files.exists(old.resolve("items.tsv.imported")));
    }

    @Test void sortsItemsSavedBeforeRoomsExisted() throws Exception {
        Path dbFile = dataDir().resolve("db").resolve("stash.db");
        Files.createDirectories(dbFile.getParent());
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dbFile); var s = c.createStatement()) {
            s.execute("CREATE TABLE items (id TEXT PRIMARY KEY, name TEXT NOT NULL, location TEXT NOT NULL,"
                + " quantity TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', has_photo INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL)");
            s.execute("INSERT INTO items (id, name, location, updated) VALUES ('aaaaaaaaaaaa', 'Drill', 'Garage, top shelf', 1)");
        }
        try (ItemStore store = new ItemStore(dbFile)) {
            Item it = store.get("aaaaaaaaaaaa");
            assertEquals("Garage", it.room);
            assertEquals("Top shelf", it.location);
        }
    }

    @Test void movesDatabaseFromPreviousLayout() throws Exception {
        Path oldDb = dataDir().resolve("stash.db");
        try (ItemStore store = new ItemStore(oldDb)) {
            store.insert(SearchTest.item("Drill", "Garage", "", 5));
        }
        new DataMigration(dataDir()).moveDatabase();
        assertFalse(Files.exists(oldDb));
        try (ItemStore store = new ItemStore(dataDir().resolve("db").resolve("stash.db"))) {
            assertEquals(1, store.count());
        }
    }
}
