package stash;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Items in a SQLite database (data/db/stash.db). Thread-safe. */
final class ItemStore implements AutoCloseable {

    private final Connection db;

    ItemStore(Path dbFile) throws Exception {
        Files.createDirectories(dbFile.getParent());
        db = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA busy_timeout = 5000");
            s.execute("""
                CREATE TABLE IF NOT EXISTS items (
                  id        TEXT PRIMARY KEY,
                  name      TEXT NOT NULL,
                  location  TEXT NOT NULL,
                  quantity  TEXT NOT NULL DEFAULT '',
                  notes     TEXT NOT NULL DEFAULT '',
                  has_photo INTEGER NOT NULL DEFAULT 0,
                  updated   INTEGER NOT NULL
                )""");
        }
    }

    synchronized int count() throws SQLException {
        try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM items")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    /** All items, most recently changed first. */
    synchronized List<Item> all() throws SQLException {
        List<Item> out = new ArrayList<>();
        try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT * FROM items ORDER BY updated DESC")) {
            while (r.next()) out.add(read(r));
        }
        return out;
    }

    synchronized Item get(String id) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("SELECT * FROM items WHERE id = ?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { return r.next() ? read(r) : null; }
        }
    }

    synchronized void insert(Item it) throws SQLException {
        try (PreparedStatement p = db.prepareStatement(
                "INSERT INTO items (id, name, location, quantity, notes, has_photo, updated) VALUES (?,?,?,?,?,?,?)")) {
            p.setString(1, it.id); p.setString(2, it.name); p.setString(3, it.location);
            p.setString(4, it.quantity); p.setString(5, it.notes);
            p.setInt(6, it.hasPhoto ? 1 : 0); p.setLong(7, it.updated);
            p.executeUpdate();
        }
    }

    /** Adds every item whose id is not stored yet, in one transaction. Returns how many were added. */
    synchronized int insertMissing(List<Item> items) throws SQLException {
        int n = 0;
        db.setAutoCommit(false);
        try {
            for (Item it : items) if (get(it.id) == null) { insert(it); n++; }
            db.commit();
        } catch (SQLException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
        return n;
    }

    synchronized void update(Item it) throws SQLException {
        try (PreparedStatement p = db.prepareStatement(
                "UPDATE items SET name=?, location=?, quantity=?, notes=?, has_photo=?, updated=? WHERE id=?")) {
            p.setString(1, it.name); p.setString(2, it.location); p.setString(3, it.quantity);
            p.setString(4, it.notes); p.setInt(5, it.hasPhoto ? 1 : 0); p.setLong(6, it.updated);
            p.setString(7, it.id);
            p.executeUpdate();
        }
    }

    synchronized void delete(String id) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("DELETE FROM items WHERE id = ?")) {
            p.setString(1, id);
            p.executeUpdate();
        }
    }

    @Override
    public synchronized void close() {
        try { db.close(); } catch (SQLException ignored) {}
    }

    private static Item read(ResultSet r) throws SQLException {
        Item it = new Item();
        it.id = r.getString("id"); it.name = r.getString("name"); it.location = r.getString("location");
        it.quantity = r.getString("quantity"); it.notes = r.getString("notes");
        it.hasPhoto = r.getInt("has_photo") != 0; it.updated = r.getLong("updated");
        return it;
    }
}
