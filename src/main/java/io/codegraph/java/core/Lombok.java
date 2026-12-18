package io.codegraph.java.core;

import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import io.codegraph.java.core.Info.TypeInfo;

import java.util.Set;

/** Finds members that Lombok generates. A call to such a member has no source declaration. */
final class Lombok {
    private static final Set<String> GETTER = Set.of("Getter", "Data", "Value");
    private static final Set<String> SETTER = Set.of("Setter", "Data");
    private static final Set<String> LOG = Set.of("Slf4j", "Log", "Log4j", "Log4j2", "CommonsLog", "XSlf4j", "Flogger", "JBossLog", "CustomLog");
    private static final Set<String> CTOR = Set.of("AllArgsConstructor", "NoArgsConstructor", "RequiredArgsConstructor", "Data", "Value", "Builder", "SuperBuilder");
    private static final Set<String> BUILDER = Set.of("Builder", "SuperBuilder");

    private Lombok() { }

    static boolean has(NodeWithAnnotations<?> n, Set<String> names) {
        for (AnnotationExpr a : n.getAnnotations()) if (names.contains(Indexer.simple(a.getNameAsString()))) return true;
        return false;
    }

    static void scan(TypeInfo ti) {
        var td = ti.decl;
        boolean typeGet = has(td, GETTER), typeSet = has(td, SETTER);
        if (has(td, LOG)) ti.lombokLog = true;
        if (has(td, CTOR)) ti.lombokCtor = true;
        if (has(td, BUILDER)) ti.lombokBuilder = true;
        if (has(td, Set.of("Data", "Value", "EqualsAndHashCode", "ToString"))) ti.lombokNames.addAll(Set.of("equals", "hashCode", "toString", "canEqual"));
        for (BodyDeclaration<?> m : td.getMembers()) {
            if (m instanceof FieldDeclaration fd) {
                boolean g = typeGet || has(fd, Set.of("Getter")), s = typeSet || has(fd, Set.of("Setter")), w = has(fd, Set.of("With"));
                for (VariableDeclarator v : fd.getVariables()) {
                    String n = v.getNameAsString();
                    String cap = Character.toUpperCase(n.charAt(0)) + n.substring(1);
                    String bare = n.length() > 2 && n.startsWith("is") && Character.isUpperCase(n.charAt(2)) ? n.substring(2) : cap;
                    if (g) { ti.lombokNames.add("get" + cap); ti.lombokNames.add("is" + cap); ti.lombokNames.add(n); }
                    if (s) { ti.lombokNames.add("set" + cap); ti.lombokNames.add("set" + bare); }
                    if (w) ti.lombokNames.add("with" + cap);
                }
            } else if (!(m instanceof com.github.javaparser.ast.body.TypeDeclaration)) {
                NodeWithAnnotations<?> na = m;
                if (has(na, BUILDER)) ti.lombokBuilder = true;
                if (has(na, CTOR) && m instanceof com.github.javaparser.ast.body.ConstructorDeclaration) ti.lombokCtor = true;
            }
        }
        if (ti.lombokBuilder) { ti.lombokNames.add("builder"); ti.lombokNames.add("toBuilder"); }
    }
}
