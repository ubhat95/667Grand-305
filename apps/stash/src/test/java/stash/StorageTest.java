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
        }
        assertTrue(Files.exists(dataDir().resolve("photos").resolve("aaaaaaaaaaaa.jpg")));
        assertTrue(Files.exists(old.resolve("items.tsv.imported")));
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
