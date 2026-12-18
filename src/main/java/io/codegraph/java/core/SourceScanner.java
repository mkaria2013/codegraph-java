package io.codegraph.java.core;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Finds the Java source files of a project. Maven and Gradle layouts (src/NAME/java) first, any .java tree as fallback. */
final class SourceScanner {
    /** One source file. rel uses forward slashes. */
    record Found(Path path, String rel, boolean test) { }

    private static final Set<String> SKIP = Set.of(".git", "node_modules", "target", "build", "out", ".gradle", ".idea", ".mvn", "buildSrc", ".svn", ".hg");

    private SourceScanner() { }

    static List<Found> scan(Path root, boolean includeTests) throws IOException {
        List<Found> found = new ArrayList<>();
        walk(root, found, true);
        if (found.isEmpty()) walk(root, found, false);
        if (!includeTests) found.removeIf(Found::test);
        found.sort(Comparator.comparing((Found f) -> f.test()).thenComparing(Found::rel));
        return found;
    }

    private static boolean skipDir(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return SKIP.contains(name) || n.startsWith("generated") || n.equals("gen-src");
    }

    private static void walk(Path root, List<Found> out, boolean srcLayoutOnly) throws IOException {
        Files.walkFileTree(root, EnumSet.noneOf(FileVisitOption.class), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
            Path srcRoot;
            boolean srcTest;

            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                String name = dir.getFileName().toString();
                if (srcRoot != null) return name.equals(".git") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                if (name.equals(".git") || skipDir(name)) return FileVisitResult.SKIP_SUBTREE;
                if (name.equals("java") && dir.getParent() != null && dir.getParent().getParent() != null
                        && "src".equals(dir.getParent().getParent().getFileName().toString())) {
                    srcRoot = dir;
                    String set = dir.getParent().getFileName().toString().toLowerCase(Locale.ROOT);
                    srcTest = set.contains("test") || set.equals("it");
                }
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path dir, IOException exc) {
                if (dir.equals(srcRoot)) srcRoot = null;
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String fn = file.getFileName().toString();
                if (!fn.endsWith(".java") || attrs.isSymbolicLink()) return FileVisitResult.CONTINUE;
                String rel = root.relativize(file).toString().replace('\\', '/');
                if (srcLayoutOnly) {
                    if (srcRoot != null) out.add(new Found(file, rel, srcTest));
                } else if (srcRoot == null) {
                    out.add(new Found(file, rel, looksLikeTest(rel)));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException exc) { return FileVisitResult.CONTINUE; }
        });
    }

    private static boolean looksLikeTest(String rel) {
        for (String seg : rel.split("/")) {
            String s = seg.toLowerCase(Locale.ROOT);
            if (s.equals("test") || s.equals("tests")) return true;
        }
        return false;
    }
}
