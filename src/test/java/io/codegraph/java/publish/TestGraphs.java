package io.codegraph.java.publish;

import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphCommit;
import io.codegraph.java.model.GraphNode;

import java.util.List;

final class TestGraphs {
    private TestGraphs() { }

    static Graph small() {
        Graph g = new Graph();
        GraphNode t = new GraphNode("com.acme.Svc", "Svc", "com.acme.Svc", "com.acme", "Service", "Type", "src/main/java/com/acme/Svc.java", 3, 20);
        t.hash = "AB";
        g.addNode(t);
        GraphNode m = new GraphNode("com.acme.Svc.run(java.lang.String)", "run", "com.acme.Svc", "com.acme", "Service", "Method", "src/main/java/com/acme/Svc.java", 5, 9);
        m.summary = "Runs \u00e4 job.";
        m.hash = "CD";
        g.addNode(m);
        g.addNode(new GraphNode("com.acme.Repo.find()", "find", "com.acme.Repo", "com.acme", "Repository", "Method", "src/main/java/com/acme/Repo.java", 4, 6));
        g.addEdge("com.acme.Svc", "com.acme.Svc.run(java.lang.String)", "contains");
        g.addEdge("com.acme.Svc.run(java.lang.String)", "com.acme.Repo.find()", "calls");
        GraphCommit c = new GraphCommit();
        c.sha = "0123456789abcdef0123456789abcdef01234567";
        c.author = "Dev One";
        c.date = "2026-01-02T03:04:05+00:00";
        c.message = "ABC-12 fix";
        c.issueKeys = List.of("ABC-12");
        c.files = List.of("src/main/java/com/acme/Svc.java");
        c.methods = List.of("com.acme.Svc.run(java.lang.String)");
        g.commits.add(c);
        return g;
    }

    static Graph big(int nodes) {
        Graph g = new Graph();
        for (int i = 0; i < nodes; i++) {
            GraphNode n = new GraphNode("com.acme.Big.method" + i + "(java.lang.String,int)", "method" + i, "com.acme.Big", "com.acme", "Other", "Method", "src/main/java/com/acme/Big.java", i + 1, i + 2);
            n.hash = "0".repeat(64);
            n.summary = "Summary text for method number " + i + " that is a little long to fill the chunk.";
            g.addNode(n);
            if (i > 0) g.addEdge("com.acme.Big.method" + i + "(java.lang.String,int)", "com.acme.Big.method" + (i - 1) + "(java.lang.String,int)", "calls");
        }
        return g;
    }

    static GraphMeta meta(Graph g) {
        return new GraphMeta("prod-1", "src-1", "demo", "main", "2026-01-01T00:00:00Z", "codegraph-java 0.1.0", "java", g.nodeCount(), g.edgeCount(), g.commits.size());
    }
}
