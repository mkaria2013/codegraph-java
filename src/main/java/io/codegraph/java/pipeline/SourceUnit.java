package io.codegraph.java.pipeline;

import com.github.javaparser.ast.CompilationUnit;

/** One parsed .java file. relPath is relative to the project root, with forward slashes. */
public record SourceUnit(String relPath, CompilationUnit cu, boolean isTest) { }
