package stash;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/** Item photos as JPEG files in data/photos/, named by item id. */
final class PhotoStore {

    static final int MAX_BYTES = 8_000_000;
    private final Path dir;

    PhotoStore(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
    }

    /** The file for a photo name like "0a1b2c3d4e5f.jpg", or null if the name is not valid. */
    Path file(String name) {
        return name.matches("[a-f0-9]{12}\\.jpg") ? dir.resolve(name) : null;
    }

    /** Saves a photo sent as a data URL ("data:image/jpeg;base64,..."). Returns false if it isn't one. */
    boolean save(String id, String dataUrl) throws IOException {
        int comma = dataUrl.indexOf(',');
        if (!dataUrl.startsWith("data:image/") || comma < 0) return false;
        byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
        if (bytes.length > MAX_BYTES) throw new IOException("Photo too large");
        Files.write(dir.resolve(id + ".jpg"), bytes);
        return true;
    }

    void delete(String id) throws IOException {
        Files.deleteIfExists(dir.resolve(id + ".jpg"));
    }
}
