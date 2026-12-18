package io.codegraph.java.git;

import io.codegraph.java.model.GraphCommit;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GitPassTest {
    static boolean gitOk;

    @BeforeAll static void probe() {
        try {
            Process p = new ProcessBuilder("git", "--version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            gitOk = p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            gitOk = false;
        }
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        assertTrue(p.waitFor(60, TimeUnit.SECONDS));
        assertEquals(0, p.exitValue(), String.join(" ", cmd) + "\n" + out);
    }

    private static void commit(Path dir, String msg) throws Exception {
        git(dir, "add", "-A");
        git(dir, "commit", "-q", "-m", msg);
    }

    private static void initRepo(Path dir) throws Exception {
        git(dir, "init", "-q");
        git(dir, "config", "user.name", "Test Author");
        git(dir, "config", "user.email", "test@example.invalid");
        git(dir, "config", "commit.gpgsign", "false");
    }

    private static ExtractionContext ctx(Path root) {
        Options o = new Options();
        o.root = root;
        return new ExtractionContext(o);
    }

    private static String lines(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= n; i++) sb.append("line ").append(i).append('\n');
        return sb.toString();
    }

    @Test void readsCommitsFilesIssueKeysAndMethods(@TempDir Path root) throws Exception {
        assumeTrue(gitOk);
        initRepo(root);
        Path f = root.resolve("src/A.java");
        Files.createDirectories(f.getParent());
        Files.writeString(f, lines(30));
        commit(root, "ABC-1 first commit\n\nbody mentions DEF-22 and abc-3");
        Files.writeString(f, lines(30).replace("line 5\n", "changed 5\n"));
        Files.writeString(root.resolve("README.md"), "hello\n");
        commit(root, "Second: touch m1 and a readme");
        Files.writeString(f, lines(30).replace("line 5\n", "changed 5\n").replace("line 25\n", "changed 25\n"));
        commit(root, "Third " + "x".repeat(300));

        ExtractionContext c = ctx(root);
        c.graph.addNode(new GraphNode("A", "A", "A", "", "Other", "Type", "src/A.java", 1, 30));
        c.graph.addNode(new GraphNode("A.m1()", "m1", "A", "", "Other", "Method", "src/A.java", 3, 8));
        c.graph.addNode(new GraphNode("A.m2()", "m2", "A", "", "Other", "Method", "src/A.java", 20, 28));
        c.graph.addNode(new GraphNode("table:T", "T", "A", "", "Table", "Table", "src/A.java", 1, 30));
        new GitPass().run(c);

        List<GraphCommit> cs = c.graph.commits;
        assertEquals(3, cs.size());
        GraphCommit third = cs.get(0), second = cs.get(1), first = cs.get(2);
        assertEquals(200, third.message.length());
        assertEquals(List.of("A.m2()"), third.methods);
        assertEquals(List.of("src/A.java"), third.files);
        assertEquals(List.of("A.m1()"), second.methods);
        assertEquals(List.of("README.md", "src/A.java"), second.files.stream().sorted().toList());
        assertEquals("Test Author", second.author);
        assertFalse(second.author.contains("@"));
        assertEquals(List.of("ABC-1", "DEF-22"), first.issueKeys);
        assertEquals("ABC-1 first commit", first.message);
        assertTrue(second.date.matches("\\d{4}-\\d{2}-\\d{2}T.*"));
        assertEquals(40, first.sha.length());
        assertTrue(first.methods.containsAll(List.of("A.m1()", "A.m2()")));
        assertFalse(first.methods.contains("A"));
        assertFalse(first.methods.contains("table:T"));
        assertNotNull(GitPass.currentRef(root));
    }

    @Test void maxCommitsLimits(@TempDir Path root) throws Exception {
        assumeTrue(gitOk);
        initRepo(root);
        for (int i = 0; i < 4; i++) {
            Files.writeString(root.resolve("f.txt"), "v" + i + "\n");
            commit(root, "c" + i);
        }
        ExtractionContext c = ctx(root);
        c.options.maxCommits = 2;
        new GitPass().run(c);
        assertEquals(2, c.graph.commits.size());
        assertEquals("c3", c.graph.commits.get(0).message);
    }

    @Test void subfolderOfRepoUsesPrefix(@TempDir Path repo) throws Exception {
        assumeTrue(gitOk);
        initRepo(repo);
        Path sub = repo.resolve("proj");
        Files.createDirectories(sub.resolve("src"));
        Files.writeString(sub.resolve("src/B.java"), lines(10));
        Files.writeString(repo.resolve("other.txt"), "x\n");
        commit(repo, "Init");
        ExtractionContext c = ctx(sub);
        c.graph.addNode(new GraphNode("B.m()", "m", "B", "", "Other", "Method", "src/B.java", 2, 4));
        new GitPass().run(c);
        assertEquals(1, c.graph.commits.size());
        assertTrue(c.graph.commits.get(0).files.contains("src/B.java"));
        assertEquals(List.of("B.m()"), c.graph.commits.get(0).methods);
    }

    @Test void notARepoGivesOneWarningAndNoFailure(@TempDir Path root) {
        assumeTrue(gitOk);
        ExtractionContext c = ctx(root);
        new GitPass().run(c);
        // If the machine puts the temp folder inside a repository, the folder is a repository and no warning is given.
        if (c.warnings.isEmpty()) return;
        assertEquals(1, c.warnings.size());
        assertTrue(c.warnings.get(0).contains("not a git repository"));
        assertTrue(c.graph.commits.isEmpty());
    }

    @Test void noGitOptionSkips(@TempDir Path root) {
        ExtractionContext c = ctx(root);
        c.options.git = false;
        new GitPass().run(c);
        assertTrue(c.warnings.isEmpty());
    }

    @Test void issueKeyRegex() {
        assertEquals(List.of("AB-1", "X_Y2-33"), GitPass.findIssueKeys("AB-1 x ab-2 X_Y2-33 AB-1 A-5"));
    }
}
