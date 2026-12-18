package io.codegraph.java.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads MyBatis mapper XML files as text. The XML parser is not used, so a DTD is never loaded and a file that is
 * not well formed does not stop the run.
 * A statement is {@code <select|insert|update|delete id="method">SQL</...>} inside {@code <mapper namespace="type">}.
 */
final class MyBatisXml {
    /** One mapper statement. namespace is the mapper interface, id is the method name, sql is plain SQL text. */
    record Statement(String namespace, String id, String sql, String file) { }

    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> SKIPPED = Set.of(".git", "node_modules", "target", "build", "out", ".gradle", ".idea", ".mvn", ".svn", ".hg");
    private static final Pattern MAPPER = Pattern.compile("<mapper\\b[^>]*\\bnamespace\\s*=\\s*[\"']([\\w.$]+)[\"']");
    private static final Pattern STATEMENT = Pattern.compile(
            "<(select|insert|update|delete)\\b([^>]*)>(.*?)</\\1\\s*>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern FRAGMENT = Pattern.compile("<sql\\b([^>]*)>(.*?)</sql\\s*>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ID = Pattern.compile("\\bid\\s*=\\s*[\"']([\\w.$]+)[\"']");
    private static final Pattern INCLUDE = Pattern.compile("<include\\b[^>]*\\brefid\\s*=\\s*[\"']([\\w.$]+)[\"'][^>]*?(?:/>|>.*?</include\\s*>)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern SELECT_KEY = Pattern.compile("<selectKey\\b.*?</selectKey\\s*>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("</?[A-Za-z][^>]*>");
    private static final Pattern PARAM = Pattern.compile("#\\{[^}]*\\}");
    private static final Pattern SUBSTITUTION = Pattern.compile("\\$\\{[^}]*\\}");

    private MyBatisXml() { }

    /** Every statement of every mapper XML file below the folder. */
    static List<Statement> scan(Path root) {
        List<Statement> out = new ArrayList<>();
        if (root == null || !Files.isDirectory(root)) return out;
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                    Path name = dir.getFileName();
                    if (!dir.equals(root) && name != null && SKIPPED.contains(name.toString().toLowerCase(Locale.ROOT))) return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
                    if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml") && a.size() <= MAX_BYTES) {
                        try {
                            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                            if (text.contains("<mapper")) out.addAll(parse(text, root.relativize(file).toString().replace('\\', '/')));
                        } catch (IOException | RuntimeException | StackOverflowError e) { /* A file that cannot be read is skipped. */ }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) { /* A folder that cannot be read is skipped. */ }
        return out;
    }

    /** Statements of one mapper file. Empty when the text is not a mapper with a namespace. */
    static List<Statement> parse(String xml, String file) {
        List<Statement> out = new ArrayList<>();
        String text = COMMENT.matcher(xml).replaceAll(" ");
        Matcher mm = MAPPER.matcher(text);
        if (!mm.find()) return out;
        String namespace = mm.group(1);
        Map<String, String> fragments = new HashMap<>();
        Matcher fm = FRAGMENT.matcher(text);
        while (fm.find()) {
            Matcher id = ID.matcher(fm.group(1));
            if (id.find()) fragments.put(id.group(1), fm.group(2));
        }
        Matcher sm = STATEMENT.matcher(text);
        while (sm.find()) {
            Matcher id = ID.matcher(sm.group(2));
            if (!id.find()) continue;
            out.add(new Statement(namespace, id.group(1), sqlText(sm.group(3), fragments), file));
        }
        return out;
    }

    /**
     * Plain SQL from a statement body or from an annotation value. Includes are replaced by their fragment, other
     * tags are removed, a {@code #{x}} parameter becomes "?", and a {@code ${x}} text substitution becomes the
     * UNKNOWN mark (the caller then decides if the table position is still readable).
     */
    static String sqlText(String body, Map<String, String> fragments) {
        String s = body == null ? "" : body;
        for (int depth = 0; depth < 4 && fragments != null; depth++) {
            Matcher im = INCLUDE.matcher(s);
            if (!im.find()) break;
            StringBuilder sb = new StringBuilder();
            im.reset();
            while (im.find()) {
                String name = im.group(1);
                String frag = fragments.get(name);
                if (frag == null && name.contains(".")) frag = fragments.get(name.substring(name.lastIndexOf('.') + 1));
                im.appendReplacement(sb, Matcher.quoteReplacement(" " + (frag == null ? String.valueOf(Lookup.UNKNOWN) : frag) + " "));
            }
            im.appendTail(sb);
            s = sb.toString();
        }
        s = SELECT_KEY.matcher(s).replaceAll(" ");
        s = s.replace("<![CDATA[", " ").replace("]]>", " ");
        s = TAG.matcher(s).replaceAll(" ");
        s = s.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'");
        s = PARAM.matcher(s).replaceAll("?");
        s = SUBSTITUTION.matcher(s).replaceAll(Matcher.quoteReplacement(String.valueOf(Lookup.UNKNOWN)));
        return s.trim();
    }
}
