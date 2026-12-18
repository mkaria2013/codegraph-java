package io.codegraph.java.publish;

import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphEdge;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectNodesTest {
    private static void write(Path p, String text) throws Exception {
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
    }

    @Test void mavenModules(@TempDir Path root) throws Exception {
        write(root.resolve("pom.xml"), "<project xmlns=\"http://maven.apache.org/POM/4.0.0\"><artifactId>parent</artifactId><packaging>pom</packaging>"
                + "<dependencyManagement><dependencies><dependency><artifactId>core</artifactId></dependency></dependencies></dependencyManagement></project>");
        write(root.resolve("core/pom.xml"), "<project><artifactId>core</artifactId></project>");
        write(root.resolve("web/pom.xml"), "<project><parent><artifactId>parent</artifactId></parent><artifactId>web</artifactId>"
                + "<dependencies><dependency><groupId>x</groupId><artifactId>core</artifactId></dependency><dependency><artifactId>spring-web</artifactId></dependency></dependencies></project>");
        write(root.resolve("web/target/pom.xml"), "<project><artifactId>ignored</artifactId></project>");
        Graph g = new Graph();
        List<String> warn = new ArrayList<>();
        assertEquals(3, ProjectNodes.add(root, g, warn));
        var web = g.node("project:web");
        assertEquals("Project", web.kind);
        assertEquals("Other", web.layer);
        assertEquals("web/pom.xml", web.file);
        assertNull(web.line);
        assertEquals(ProjectNodes.EMPTY_HASH, web.hash);
        assertNull(g.node("project:ignored"));
        List<GraphEdge> edges = new ArrayList<>(g.edges());
        assertEquals(List.of(new GraphEdge("project:web", "project:core", "references")), edges);
    }

    @Test void gradleSubprojects(@TempDir Path root) throws Exception {
        write(root.resolve("settings.gradle"), "rootProject.name = 'shop'\ninclude 'api', 'lib:util'");
        write(root.resolve("build.gradle"), "plugins { id 'java' }");
        write(root.resolve("api/build.gradle"), "dependencies {\n implementation project(':lib:util')\n // implementation project(':ghost')\n testImplementation project(path: ':lib:util')\n}");
        write(root.resolve("lib/util/build.gradle.kts"), "dependencies { api(project(\":api\")) }");
        Graph g = new Graph();
        assertEquals(3, ProjectNodes.add(root, g, new ArrayList<>()));
        assertNotNull(g.node("project:shop"));
        assertEquals("api/build.gradle", g.node("project:api").file);
        assertTrue(g.edges().contains(new GraphEdge("project:api", "project:util", "references")));
        assertTrue(g.edges().contains(new GraphEdge("project:util", "project:api", "references")));
        assertEquals(2, g.edgeCount());
    }

    @Test void noBuildFilesNoNodes(@TempDir Path root) {
        assertEquals(0, ProjectNodes.add(root, new Graph(), new ArrayList<>()));
    }
}
