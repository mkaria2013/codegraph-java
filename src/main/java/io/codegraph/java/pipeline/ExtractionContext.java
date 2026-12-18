package io.codegraph.java.pipeline;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.TypeDeclaration;
import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphNode;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared state of one extraction.
 * CorePass fills units, typesByFqn, declIds and the member nodes. Later passes read them.
 */
public final class ExtractionContext {
    public final Options options;
    public final Graph graph = new Graph();

    /** All parsed files. Filled by CorePass. */
    public final List<SourceUnit> units = new ArrayList<>();

    /** Fully qualified name (inner types with '.') -> type declaration. Filled by CorePass. */
    public final Map<String, TypeDeclaration<?>> typesByFqn = new LinkedHashMap<>();

    /** AST declaration (type, method, constructor, field variable, enum constant, record component) -> node id. Filled by CorePass. */
    public final IdentityHashMap<Node, String> declIds = new IdentityHashMap<>();

    /** Type declaration -> relative file path. Filled by CorePass. */
    public final IdentityHashMap<TypeDeclaration<?>, String> typeFiles = new IdentityHashMap<>();

    /**
     * Calls to methods that are not declared in project source. Filled by CorePass. Calls with a receiver type in java.* or javax.*
     * are not recorded, except java.sql.*, javax.sql.*, javax.persistence.* and jakarta.*.
     */
    public final List<ExternalCall> externalCalls = new ArrayList<>();

    /** Warnings for the user (one line each, no source code). */
    public final List<String> warnings = new ArrayList<>();

    /** Counters for the "Quality:" line, for example callsResolved, callsUnresolved, filesParsed, filesFailed. */
    public final Map<String, Long> stats = new LinkedHashMap<>();

    public ExtractionContext(Options options) { this.options = options; }

    /** Node id of an AST declaration, or null when the declaration has no node. */
    public String idOf(Node declaration) { return declIds.get(declaration); }

    /** Graph node of an AST declaration, or null. */
    public GraphNode nodeOf(Node declaration) {
        String id = declIds.get(declaration);
        return id == null ? null : graph.node(id);
    }

    public void count(String key, long add) { stats.merge(key, add, Long::sum); }

    public void warn(String message) { if (warnings.size() < 200) warnings.add(message); }
}
