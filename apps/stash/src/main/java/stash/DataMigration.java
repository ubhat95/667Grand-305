package stash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves data saved by earlier versions of Stash into the current layout:
 *
 * <pre>
 *   apps/stash/data/db/stash.db     items  (current)
 *   apps/stash/data/photos/         photos (current)
 * </pre>
 *
 * Earlier places, checked in order: apps/stash/data/stash.db, data/stash/ at the repo root,
 * and the first version's items.tsv (+ photos/) in apps/stash/data/ or data/ at the repo root.
 * Runs at start-up and does nothing once everything is in place.
 */
final class DataMigration {

    private final Path dataDir, dbFile, photosDir, repoRoot;

    DataMigration(Path dataDir) {
        this.dataDir = dataDir;
        this.dbFile = dataDir.resolve("db").resolve("stash.db");
        this.photosDir = dataDir.resolve("photos");
        this.repoRoot = dataDir.toAbsolutePath().getParent().getParent().getParent(); // apps/stash/data -> repo
    }

    /** Moves an older database file into db/, before the store opens it. */
    void moveDatabase() throws IOException {
        if (Files.exists(dbFile)) return;
        for (Path oldDir : List.of(dataDir, repoRoot.resolve("data").resolve("stash"))) {
            Path old = oldDir.resolve("stash.db");
            if (!Files.exists(old)) continue;
            Files.createDirectories(dbFile.getParent());
            Files.move(old, dbFile);
            moveFiles(oldDir.resolve("photos"), "*");
            System.out.println("  Stash: moved your saved items from " + old + " to " + dbFile);
            return;
        }
    }

    /** Imports the first version's items.tsv files into the store. */
    void importTextFiles(ItemStore store) throws Exception {
        for (Path dir : List.of(dataDir, repoRoot.resolve("data"))) {
            Path tsv = dir.resolve("items.tsv");
            if (!Files.exists(tsv)) continue;
            int n = store.insertMissing(readTsv(tsv));
            moveFiles(dir.resolve("photos"), "*.jpg");
            Files.move(tsv, dir.resolve("items.tsv.imported"), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("  Stash: imported " + n + " items from " + tsv + " (kept as items.tsv.imported).");
        }
    }

    private void moveFiles(Path from, String glob) throws IOException {
        if (!Files.isDirectory(from) || from.toAbsolutePath().equals(photosDir.toAbsolutePath())) return;
        Files.createDirectories(photosDir);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(from, glob)) {
            for (Path p : ds) {
                Path to = photosDir.resolve(p.getFileName().toString());
                if (Files.isRegularFile(p) && !Files.exists(to)) Files.move(p, to);
            }
        }
    }

    static List<Item> readTsv(Path tsv) throws IOException {
        List<Item> out = new ArrayList<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 7) continue;
            Item it = new Item();
            it.id = unescape(f[0]); it.name = unescape(f[1]); it.location = unescape(f[2]);
            String[] rs = Rooms.split(it.location);
            it.room = rs[0]; it.location = rs[1];
            it.quantity = unescape(f[3]); it.notes = unescape(f[4]);
            it.hasPhoto = "1".equals(f[5]);
            it.updated = Long.parseLong(f[6]);
            out.add(it);
        }
        return out;
    }

    static String unescape(String s) {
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
}
