package io.codegraph.java.core;

import com.github.javaparser.Range;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.nodeTypes.NodeWithJavadoc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/** Text helpers: source slices, hashes, Javadoc summaries. */
final class Text {
    private static final Pattern WS = Pattern.compile("\\s+");
    private static final Pattern INLINE_TAG = Pattern.compile("\\{@\\w+\\s+([^}]*)\\}");
    private static final Pattern HTML = Pattern.compile("<[^>]+>");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?](\\s|$)");

    private Text() { }

    /** The source text of one file with line offsets. */
    static final class Source {
        final String text;
        private final int[] lineStart;

        Source(String text) {
            this.text = text;
            int n = 1;
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
            lineStart = new int[n + 1];
            int k = 1;
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') lineStart[k++] = i + 1;
            lineStart[n] = text.length();
        }

        private int offset(int line, int col) {
            if (line < 1) return 0;
            if (line >= lineStart.length) return text.length();
            return Math.min(text.length(), lineStart[line - 1] + Math.max(0, col - 1));
        }

        String slice(Node n) {
            Range r = n.getRange().orElse(null);
            if (r == null) return "";
            int a = offset(r.begin.line, r.begin.column);
            int b = Math.min(text.length(), offset(r.end.line, r.end.column) + 1);
            return a >= b ? "" : text.substring(a, b);
        }
    }

    static String normalize(String s) { return WS.matcher(s).replaceAll(" ").trim(); }

    static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(Character.toUpperCase(Character.forDigit((b >> 4) & 15, 16))).append(Character.toUpperCase(Character.forDigit(b & 15, 16)));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String hash(Source src, Node n) { return sha256(normalize(src.slice(n))); }

    /** First sentence of the Javadoc of a declaration, at most 200 characters, or null. */
    static String summary(Node n) {
        if (!(n instanceof NodeWithJavadoc<?> d)) return null;
        var jd = d.getJavadocComment();
        if (jd.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (String line : jd.get().getContent().split("\\R")) {
            String t = line.strip();
            while (t.startsWith("*")) t = t.substring(1).strip();
            if (t.startsWith("@")) break;
            if (t.isEmpty() && sb.length() > 0) break;
            if (sb.length() > 0) sb.append(' ');
            sb.append(t);
        }
        String s = INLINE_TAG.matcher(sb).replaceAll("$1");
        s = HTML.matcher(s).replaceAll(" ");
        s = normalize(s);
        if (s.isEmpty()) return null;
        var m = SENTENCE_END.matcher(s);
        if (m.find()) s = s.substring(0, m.start() + 1);
        if (s.length() > 200) s = s.substring(0, 200);
        return s;
    }
}
