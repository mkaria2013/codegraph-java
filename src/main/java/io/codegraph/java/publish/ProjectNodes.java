package io.codegraph.java.publish;

import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds one node project:&lt;module&gt; per Maven module or Gradle subproject, and "references" edges between modules.
 * It reads pom.xml and build.gradle(.kts) as text. It does not run Maven or Gradle.
 * The node format is the Project node of the .NET graphs (kind Project, layer Other, empty-string hash, no line).
 */
public final class ProjectNodes {
    /** SHA-256 of the empty string, as in the .NET Project nodes. */
    static final String EMPTY_HASH = "E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855";
    private static final Set<String> SKIP_DIRS = Set.of("target", "build", ".git", ".gradle", ".idea", "node_modules", "out", ".mvn");
    private static final Pattern GRADLE_PROJECT = Pattern.compile("project\\(\\s*(?:path\\s*[:=]\\s*)?['\"]:?([^'\"]+)['\"]");

    private ProjectNodes() { }

    private static final class Module {
        String name;
        String dir;       // relative to root, forward slashes, "" for the root
        String file;      // pom.xml or build.gradle path, relative
        final Set<String> mavenDeps = new LinkedHashSet<>();
        final Set<String> gradleDeps = new LinkedHashSet<>();   // project paths as written, ':' replaced by '/'
    }

    public static int add(ExtractionContext ctx) {
        List<String> warnings = new ArrayList<>();
        int n = add(ctx.options.root, ctx.graph, warnings);
        warnings.forEach(ctx::warn);
        return n;
    }

    /** Returns the number of project nodes added. */
    public static int add(Path root, Graph graph, List<String> warnings) {
        Map<String, Module> byDir = new LinkedHashMap<>();
        List<Path> buildFiles = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                    Path name = dir.getFileName();
                    if (!dir.equals(root) && name != null && SKIP_DIRS.contains(name.toString())) return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    String n = f.getFileName().toString();
                    if (n.equals("pom.xml") || n.equals("build.gradle") || n.equals("build.gradle.kts")) buildFiles.add(f);
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path f, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) {
            warnings.add("Project nodes: the folder could not be scanned.");
            return 0;
        }
        buildFiles.sort(null);
        // Maven first, so that the pom artifactId names the module.
        for (Path f : buildFiles) if (f.getFileName().toString().equals("pom.xml")) readPom(root, f, byDir, warnings);
        for (Path f : buildFiles) if (!f.getFileName().toString().equals("pom.xml")) readGradle(root, f, byDir, warnings);

        Map<String, Module> byName = new LinkedHashMap<>();
        int added = 0;
        for (Module m : byDir.values()) {
            if (byName.containsKey(m.name)) {
                warnings.add("Project nodes: two modules have the name " + m.name + ". The second one is skipped.");
                continue;
            }
            byName.put(m.name, m);
            GraphNode node = new GraphNode("project:" + m.name, m.name, m.name, "", "Other", "Project", m.file, null, null);
            node.hash = EMPTY_HASH;
            if (graph.addNode(node) == node) added++;
        }
        for (Module m : byName.values()) {
            for (String dep : m.mavenDeps) {
                Module target = byName.get(dep);
                if (target != null && target != m) graph.addEdge("project:" + m.name, "project:" + target.name, "references");
            }
            for (String path : m.gradleDeps) {
                Module target = byDir.get(path);
                if (target == null) {
                    // A path like "a/b" can also be written relative to the settings folder. Try the last segment.
                    String last = path.substring(path.lastIndexOf('/') + 1);
                    target = byName.get(last);
                }
                if (target != null && target != m && byName.get(target.name) == target) {
                    graph.addEdge("project:" + m.name, "project:" + target.name, "references");
                }
            }
        }
        return added;
    }

    private static String rel(Path root, Path p) {
        String r = root.relativize(p).toString().replace('\\', '/');
        return r;
    }

    private static void readPom(Path root, Path pom, Map<String, Module> byDir, List<String> warnings) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Document doc = f.newDocumentBuilder().parse(Files.newInputStream(pom));
            Element project = doc.getDocumentElement();
            String artifactId = childText(project, "artifactId");
            Path dirPath = pom.getParent();
            String dir = rel(root, dirPath);
            Module m = new Module();
            m.dir = dir;
            m.file = rel(root, pom);
            m.name = artifactId != null && !artifactId.isBlank() && !artifactId.contains("${") ? artifactId.trim()
                    : (dirPath.getFileName() == null ? "project" : dirPath.getFileName().toString());
            Element deps = child(project, "dependencies");
            if (deps != null) {
                for (Node c = deps.getFirstChild(); c != null; c = c.getNextSibling()) {
                    if (c instanceof Element e && e.getTagName().equals("dependency")) {
                        String a = childText(e, "artifactId");
                        if (a != null) m.mavenDeps.add(a.trim());
                    }
                }
            }
            byDir.put(dir, m);
        } catch (Exception e) {
            warnings.add("Project nodes: " + rel(root, pom) + " could not be read.");
        }
    }

    private static void readGradle(Path root, Path file, Map<String, Module> byDir, List<String> warnings) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            Path dirPath = file.getParent();
            String dir = rel(root, dirPath);
            Module m = byDir.get(dir);
            if (m == null) {
                m = new Module();
                m.dir = dir;
                m.file = rel(root, file);
                String name = dirPath.getFileName() == null ? "project" : dirPath.getFileName().toString();
                if (dir.isEmpty()) name = rootProjectName(dirPath, name);
                m.name = name;
                byDir.put(dir, m);
            }
            Matcher mt = GRADLE_PROJECT.matcher(stripComments(text));
            while (mt.find()) m.gradleDeps.add(mt.group(1).replace(':', '/'));
        } catch (IOException e) {
            warnings.add("Project nodes: " + rel(root, file) + " could not be read.");
        }
    }

    private static final Pattern ROOT_NAME = Pattern.compile("rootProject\\.name\\s*=\\s*['\"]([^'\"]+)['\"]");

    private static String rootProjectName(Path dir, String fallback) {
        for (String s : new String[] {"settings.gradle", "settings.gradle.kts"}) {
            try {
                Path p = dir.resolve(s);
                if (Files.isRegularFile(p)) {
                    Matcher m = ROOT_NAME.matcher(Files.readString(p, StandardCharsets.UTF_8));
                    if (m.find()) return m.group(1);
                }
            } catch (IOException ignored) {
                // Use the folder name.
            }
        }
        return fallback;
    }

    private static String stripComments(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static Element child(Element parent, String tag) {
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element e && e.getTagName().equals(tag)) return e;
        }
        return null;
    }

    private static String childText(Element parent, String tag) {
        Element e = child(parent, tag);
        return e == null ? null : e.getTextContent();
    }
}
