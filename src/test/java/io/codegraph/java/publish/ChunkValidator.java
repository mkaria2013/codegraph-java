package io.codegraph.java.publish;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.regex.Pattern;

/** Java port of validateChunk in codegraph/src/sql/ingest.js. Returns an error text, or null when the chunk is valid. */
public final class ChunkValidator {
    static final List<String> EDGE_TYPES = List.of("calls", "implements", "http", "route", "renders", "contains", "references", "executes", "reads", "writes", "joins");
    static final int MAX_CHUNKS = 500;
    static final int MAX_CHUNK_BYTES = 2 * 1024 * 1024;
    private static final Pattern ID_RE = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ChunkValidator() { }

    private static boolean isStr(JsonNode v, int max) {
        return v != null && v.isTextual() && v.asText().length() > 0 && v.asText().length() <= max;
    }

    private static boolean isInt(JsonNode v) { return v != null && v.isIntegralNumber(); }

    public static String validate(byte[] body) {
        if (body.length > MAX_CHUNK_BYTES) return "body too large";
        JsonNode c;
        try {
            c = MAPPER.readTree(body);
        } catch (Exception e) {
            return "body is not valid JSON";
        }
        return validate(c);
    }

    public static String validate(JsonNode c) {
        if (c == null || !c.isObject()) return "body must be a JSON object";
        if (!isInt(c.get("protocol")) || c.get("protocol").asInt() != 1) return "protocol must be 1";
        JsonNode uploadId = c.get("uploadId");
        if (uploadId == null || !uploadId.isTextual() || !ID_RE.matcher(uploadId.asText()).matches()) return "uploadId must be 8 to 64 characters of A-Z a-z 0-9 _ -";
        if (!isStr(c.get("sourceId"), 190)) return "sourceId is required (at most 190 characters)";
        if (!isInt(c.get("total")) || c.get("total").asInt() < 1 || c.get("total").asInt() > MAX_CHUNKS) return "total must be an integer from 1 to " + MAX_CHUNKS;
        int total = c.get("total").asInt();
        if (!isInt(c.get("index")) || c.get("index").asInt() < 0 || c.get("index").asInt() >= total) return "index must be an integer from 0 to total-1";
        if (c.get("index").asInt() == 0) {
            JsonNode m = c.get("meta");
            if (m == null || !m.isObject()) return "chunk 0 needs meta";
            if (!isStr(m.get("productId"), 190)) return "meta.productId is required (at most 190 characters)";
            if (m.has("sourceId") && !m.get("sourceId").equals(c.get("sourceId"))) return "meta.sourceId must equal sourceId";
        }
        for (String key : new String[] {"nodes", "edges", "commits"}) {
            if (c.has(key) && !c.get(key).isArray()) return key + " must be an array";
        }
        for (JsonNode n : c.path("nodes")) {
            if (n == null || !n.isObject() || !isStr(n.get("id"), 20000)) return "every node needs a string id";
            if (!n.path("name").isTextual() || !n.path("layer").isTextual()) return "every node needs name and layer";
        }
        for (JsonNode e : c.path("edges")) {
            if (e == null || !isStr(e.get("from"), 20000) || !isStr(e.get("to"), 20000)) return "every edge needs from and to";
            if (!e.path("type").isTextual() || !EDGE_TYPES.contains(e.get("type").asText())) return "unknown edge type";
        }
        for (JsonNode m : c.path("commits")) {
            if (m == null || !isStr(m.get("sha"), 64)) return "every commit needs a sha";
            for (String f : new String[] {"issueKeys", "files", "methods"}) {
                if (m.has(f) && !m.get(f).isArray()) return "commit " + f + " must be an array";
            }
        }
        return null;
    }
}
