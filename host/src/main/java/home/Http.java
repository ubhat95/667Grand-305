package home;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Small HTTP helpers shared by the host and every app. */
public final class Http {

    private Http() {}

    /** A handler that may throw; errors become a JSON 500 response. */
    @FunctionalInterface
    public interface Handler { void handle(HttpExchange ex) throws Exception; }

    public static void handle(HttpExchange ex, Handler h) {
        try { h.handle(ex); }
        catch (Exception e) {
            System.err.println("Error on " + ex.getRequestURI() + ": " + e);
            try { sendJson(ex, 500, "{\"error\":" + json("Something went wrong: " + e.getMessage()) + "}"); }
            catch (IOException ignored) {}
        }
    }

    public static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        if (!ex.getResponseHeaders().containsKey("Cache-Control"))
            ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        ex.close();
    }

    public static void sendText(HttpExchange ex, int code, String text) throws IOException {
        send(ex, code, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    public static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        send(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    public static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        send(ex, 302, "text/plain", new byte[0]);
    }

    private static final Map<String, String> TYPES = Map.ofEntries(
        Map.entry("html", "text/html; charset=utf-8"),
        Map.entry("js", "text/javascript; charset=utf-8"),
        Map.entry("css", "text/css; charset=utf-8"),
        Map.entry("json", "application/json; charset=utf-8"),
        Map.entry("webmanifest", "application/manifest+json"),
        Map.entry("png", "image/png"),
        Map.entry("jpg", "image/jpeg"),
        Map.entry("svg", "image/svg+xml"),
        Map.entry("webp", "image/webp"),
        Map.entry("ico", "image/x-icon"));

    public static String contentType(String fileName) {
        String ext = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();
        return TYPES.getOrDefault(ext, "application/octet-stream");
    }

    /**
     * Serves a file packaged under {@code staticRoot} (e.g. "/stash/static/") for a request
     * path under {@code base} (e.g. "/stash/"). The base itself serves index.html.
     */
    public static void serveStatic(HttpExchange ex, String base, Class<?> owner, String staticRoot) throws IOException {
        String rel = ex.getRequestURI().getPath().substring(base.length());
        if (rel.isEmpty()) rel = "index.html";
        if (rel.contains("..") || rel.contains("\\") || rel.startsWith("/")) { sendText(ex, 404, "Not found"); return; }
        byte[] body = resource(owner, staticRoot + rel);
        if (body == null) { sendText(ex, 404, "Not found"); return; }
        send(ex, 200, contentType(rel), body);
    }

    /** Reads a packaged file, or null if there is none. */
    public static byte[] resource(Class<?> owner, String path) throws IOException {
        try (InputStream in = owner.getResourceAsStream(path)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    public static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    /** Parses a URL-encoded form body or query string. */
    public static Map<String, String> parseForm(String body) {
        Map<String, String> m = new HashMap<>();
        if (body == null || body.isEmpty()) return m;
        for (String pair : body.split("&")) {
            int i = pair.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? pair : pair.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
            m.put(k, v);
        }
        return m;
    }

    /** A JSON string literal. */
    public static String json(String s) {
        if (s == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                case '<' -> b.append("\\u003c");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    public static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
