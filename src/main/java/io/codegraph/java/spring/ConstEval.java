package io.codegraph.java.spring;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.CharLiteralExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.IntegerLiteralExpr;
import com.github.javaparser.ast.expr.LongLiteralExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;

/** Evaluates string constants: literals, concatenation, and references to static final fields of project types. */
final class ConstEval {
    /** Stands for a part that is not constant. Only used when the caller allows unknown parts. */
    static final String UNKNOWN = "{?}";
    private static final int MAX_DEPTH = 12;

    private final TypeIndex idx;

    ConstEval(TypeIndex idx) { this.idx = idx; }

    /** Returns the value, or null when it is not a constant (or when an unknown part is not allowed). */
    String eval(Expression e, TypeDeclaration<?> ctx, boolean unknownOk) {
        return eval(e, ctx, unknownOk, 0);
    }

    private String eval(Expression e, TypeDeclaration<?> ctx, boolean unknownOk, int depth) {
        if (e == null || depth > MAX_DEPTH) return null;
        if (e instanceof StringLiteralExpr s) return s.asString();
        if (e instanceof TextBlockLiteralExpr t) return t.asString();
        if (e instanceof IntegerLiteralExpr i) return i.getValue();
        if (e instanceof LongLiteralExpr l) return l.getValue();
        if (e instanceof CharLiteralExpr c) return c.getValue();
        if (e instanceof EnclosedExpr en) return eval(en.getInner(), ctx, unknownOk, depth + 1);
        if (e instanceof BinaryExpr b) {
            if (b.getOperator() != BinaryExpr.Operator.PLUS) return null;
            String l = eval(b.getLeft(), ctx, unknownOk, depth + 1);
            String r = eval(b.getRight(), ctx, unknownOk, depth + 1);
            if (l == null) { if (!unknownOk) return null; l = UNKNOWN; }
            if (r == null) { if (!unknownOk) return null; r = UNKNOWN; }
            if (l.equals(UNKNOWN) && r.equals(UNKNOWN)) return null;
            return l + r;
        }
        if (e instanceof NameExpr n) {
            Hit h = lookup(n.getNameAsString(), ctx, depth, true);
            return h == null ? null : eval(h.var.getInitializer().orElse(null), h.owner, unknownOk, depth + 1);
        }
        if (e instanceof FieldAccessExpr f) {
            Expression scope = f.getScope();
            if (!(scope instanceof NameExpr) && !(scope instanceof FieldAccessExpr)) return null;
            TypeDeclaration<?> t = idx.resolve(scope.toString(), ctx);
            if (t == null) return null;
            Hit h = lookup(f.getNameAsString(), t, depth, false);
            return h == null ? null : eval(h.var.getInitializer().orElse(null), h.owner, unknownOk, depth + 1);
        }
        return null;
    }

    private record Hit(TypeDeclaration<?> owner, VariableDeclarator var) { }

    private static boolean isConstant(TypeDeclaration<?> owner, FieldDeclaration f) {
        return (f.isStatic() && f.isFinal()) || TypeIndex.isInterface(owner);
    }

    private Hit inType(String name, TypeDeclaration<?> t) {
        for (BodyDeclaration<?> m : t.getMembers()) {
            if (m instanceof FieldDeclaration f && isConstant(t, f)) {
                for (VariableDeclarator v : f.getVariables()) {
                    if (v.getNameAsString().equals(name) && v.getInitializer().isPresent()) return new Hit(t, v);
                }
            }
        }
        return null;
    }

    private Hit lookup(String name, TypeDeclaration<?> start, int depth, boolean lexical) {
        if (start == null || depth > MAX_DEPTH) return null;
        for (TypeDeclaration<?> t = start; t != null; t = lexical ? idx.outer(t) : null) {
            Hit h = inType(name, t);
            if (h != null) return h;
            for (TypeDeclaration<?> s : idx.allSupers(t)) {
                h = inType(name, s);
                if (h != null) return h;
            }
        }
        if (!lexical) return null;
        CompilationUnit cu = start.findCompilationUnit().orElse(null);
        if (cu == null) return null;
        for (ImportDeclaration im : cu.getImports()) {
            if (!im.isStatic()) continue;
            String imp = im.getNameAsString();
            if (im.isAsterisk()) {
                TypeDeclaration<?> t = idx.resolve(imp, start);
                Hit h = t == null ? null : lookup(name, t, depth + 1, false);
                if (h != null) return h;
            } else if (TypeIndex.lastSegment(imp).equals(name) && imp.lastIndexOf('.') > 0) {
                TypeDeclaration<?> t = idx.resolve(imp.substring(0, imp.lastIndexOf('.')), start);
                Hit h = t == null ? null : lookup(name, t, depth + 1, false);
                if (h != null) return h;
            }
        }
        return null;
    }
}
