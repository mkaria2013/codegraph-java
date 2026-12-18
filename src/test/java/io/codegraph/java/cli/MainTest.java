package io.codegraph.java.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.codegraph.java.pipeline.Options;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {
    private static int run(ByteArrayOutputStream out, ByteArrayOutputStream err, String... args) {
        return Main.run(args, new PrintStream(out, true), new PrintStream(err, true));
    }

    @Test void helpAndVersion() {
        ByteArrayOutputStream o = new ByteArrayOutputStream(), e = new ByteArrayOutputStream();
        assertEquals(0, run(o, e, "--help"));
        assertTrue(o.toString().contains("--publish"));
        o.reset();
        assertEquals(0, run(o, e, "--version"));
        assertTrue(o.toString().startsWith("codegraph-java "));
    }

    @Test void badArguments(@TempDir Path dir) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(), e = new ByteArrayOutputStream();
        assertEquals(2, run(o, e));
        assertEquals(2, run(o, e, "--bogus"));
        assertEquals(2, run(o, e, dir.resolve("missing").toString()));
        assertEquals(2, run(o, e, dir.toString(), "--max-commits", "abc"));
        assertEquals(2, run(o, e, dir.toString(), "--publish"));
        assertEquals(2, run(o, e, dir.toString(), "--publish", "--product", "p"));
        assertEquals(2, run(o, e, dir.toString(), "--out"));
    }

    @Test void parsesAllOptions(@TempDir Path dir) {
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        Options o = Main.parse(new String[] {dir.toString(), "--out", "g.json", "--product", "p", "--source", "s", "--publish", "--url-file", "u.txt",
                "--classpath", "a.jar;b.jar", "--no-git", "--max-commits", "7", "--verbose"}, new PrintStream(e));
        assertNotNull(o);
        assertEquals("p", o.productId);
        assertEquals("s", o.sourceId);
        assertTrue(o.publish && o.verbose && !o.git);
        assertEquals(7, o.maxCommits);
        assertEquals(2, o.classpathJars.size());
        assertEquals(Path.of("u.txt"), o.urlFile);
    }

    @Test void missingUrlFileFailsBeforeExtraction(@TempDir Path dir) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(), e = new ByteArrayOutputStream();
        int code = run(o, e, dir.toString(), "--publish", "--product", "p", "--source", "s", "--url-file", dir.resolve("nope.txt").toString());
        assertEquals(2, code);
        assertTrue(e.toString().contains("upload URL is missing"));
    }

    @Test void extractsAndWritesGraphFile(@TempDir Path dir) throws Exception {
        Path proj = Files.createDirectory(dir.resolve("demo-app"));
        Files.writeString(proj.resolve("pom.xml"), "<project><artifactId>demo-app</artifactId></project>");
        Path out = dir.resolve("out/graph.json");
        ByteArrayOutputStream o = new ByteArrayOutputStream(), e = new ByteArrayOutputStream();
        int code = run(o, e, proj.toString(), "--out", out.toString(), "--no-git", "--product", "p", "--source", "s");
        assertEquals(0, code, e.toString());
        JsonNode root = new ObjectMapper().readTree(Files.readAllBytes(out));
        assertEquals("demo-app", root.get("meta").get("solution").asText());
        assertEquals("java", root.get("meta").get("language").asText());
        assertEquals("unknown", root.get("meta").get("ref").asText());
        assertTrue(root.get("meta").get("tool").asText().startsWith("codegraph-java "));
        assertEquals("project:demo-app", root.get("nodes").get(0).get("id").asText());
        assertTrue(o.toString().contains("Graph ready:"));
    }
}
