package io.codegraph.java.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The inherited methods of the Spring Data repository interfaces that a project calls. Each entry gives the declaring interface,
 * the parameter types as written in the library, and if the method reads or writes.
 */
final class ClosedSignatures {
    /** One library method. disc is a word in the type of the argument that picks this overload (or null). */
    record Sig(String owner, String ownerFqn, int typeArgs, String name, String params, int argc, int discArg, String disc, boolean write) { }

    private static final String DATA = "org.springframework.data.repository.";
    private static final String JPA = "org.springframework.data.jpa.repository.";
    private static final String DOMAIN = "org.springframework.data.domain.";
    static final List<Sig> ALL = new ArrayList<>();

    private static void add(String owner, String ownerFqn, int typeArgs, String name, String params, int argc, int discArg, String disc, boolean write) {
        ALL.add(new Sig(owner, ownerFqn, typeArgs, name, params, argc, discArg, disc, write));
    }

    static {
        String c = "CrudRepository";
        String cf = DATA + c;
        add(c, cf, 2, "save", "S", 1, -1, null, true);
        add(c, cf, 2, "saveAll", "java.lang.Iterable<S>", 1, -1, null, true);
        add(c, cf, 2, "findById", "ID", 1, -1, null, false);
        add(c, cf, 2, "existsById", "ID", 1, -1, null, false);
        add(c, cf, 2, "findAll", "", 0, -1, null, false);
        add(c, cf, 2, "findAllById", "java.lang.Iterable<ID>", 1, -1, null, false);
        add(c, cf, 2, "count", "", 0, -1, null, false);
        add(c, cf, 2, "deleteById", "ID", 1, -1, null, true);
        add(c, cf, 2, "delete", "T", 1, -1, null, true);
        add(c, cf, 2, "deleteAllById", "java.lang.Iterable<?extendsID>", 1, -1, null, true);
        add(c, cf, 2, "deleteAll", "java.lang.Iterable<?extendsT>", 1, -1, null, true);
        add(c, cf, 2, "deleteAll", "", 0, -1, null, true);
        String p = "PagingAndSortingRepository";
        String pf = DATA + p;
        add(p, pf, 2, "findAll", DOMAIN + "Sort", 1, 0, "Sort", false);
        add(p, pf, 2, "findAll", DOMAIN + "Pageable", 1, 0, "Page", false);
        String j = "JpaRepository";
        String jf = JPA + j;
        add(j, jf, 2, "flush", "", 0, -1, null, true);
        add(j, jf, 2, "saveAndFlush", "S", 1, -1, null, true);
        add(j, jf, 2, "saveAllAndFlush", "java.lang.Iterable<S>", 1, -1, null, true);
        add(j, jf, 2, "deleteAllInBatch", "java.lang.Iterable<T>", 1, -1, null, true);
        add(j, jf, 2, "deleteAllInBatch", "", 0, -1, null, true);
        add(j, jf, 2, "deleteAllByIdInBatch", "java.lang.Iterable<ID>", 1, -1, null, true);
        add(j, jf, 2, "getOne", "ID", 1, -1, null, false);
        add(j, jf, 2, "getById", "ID", 1, -1, null, false);
        add(j, jf, 2, "getReferenceById", "ID", 1, -1, null, false);
        String q = "QueryByExampleExecutor";
        String qf = DATA + "query." + q;
        add(q, qf, 1, "findOne", DOMAIN + "Example<S>", 1, 0, "Example", false);
        add(q, qf, 1, "findAll", DOMAIN + "Example<S>", 1, 0, "Example", false);
        add(q, qf, 1, "findAll", DOMAIN + "Example<S>," + DOMAIN + "Sort", 2, 1, "Sort", false);
        add(q, qf, 1, "findAll", DOMAIN + "Example<S>," + DOMAIN + "Pageable", 2, 1, "Page", false);
        add(q, qf, 1, "count", DOMAIN + "Example<S>", 1, 0, "Example", false);
        add(q, qf, 1, "exists", DOMAIN + "Example<S>", 1, 0, "Example", false);
        String s = "JpaSpecificationExecutor";
        String sf = JPA + s;
        String spec = "org.springframework.data.jpa.domain.Specification<T>";
        add(s, sf, 1, "findOne", spec, 1, 0, "Specification", false);
        add(s, sf, 1, "findAll", spec, 1, 0, "Specification", false);
        add(s, sf, 1, "findAll", spec + "," + DOMAIN + "Pageable", 2, 1, "Page", false);
        add(s, sf, 1, "findAll", spec + "," + DOMAIN + "Sort", 2, 1, "Sort", false);
        add(s, sf, 1, "count", spec, 1, 0, "Specification", false);
        add(s, sf, 1, "exists", spec, 1, 0, "Specification", false);
        add(s, sf, 1, "delete", spec, 1, 0, "Specification", true);
    }

    private ClosedSignatures() { }

    /** Library interfaces that a repository interface has, including the ones that a listed interface extends. */
    static Set<String> closure(Set<String> declared) {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(declared);
        if (all.contains("JpaRepository") || all.contains("ListCrudRepository") || all.contains("ListPagingAndSortingRepository")) {
            all.add("CrudRepository");
            all.add("PagingAndSortingRepository");
        }
        if (all.contains("JpaRepository")) all.add("QueryByExampleExecutor");
        if (all.contains("PagingAndSortingRepository") && !all.contains("ListPagingAndSortingRepository") && !all.contains("JpaRepository")) {
            // Spring Data 2 extended CrudRepository; Spring Data 3 does not. The interface of the call decides, so keep as declared.
            all.add("PagingAndSortingRepository");
        }
        return all;
    }

    /** Picks one overload from the candidates, or null when it is not sure. hints are texts that tell the type of each argument (or null). */
    static Sig select(List<Sig> candidates, List<String> hints) {
        List<Sig> matches = new ArrayList<>();
        for (Sig sig : candidates) {
            if (sig.disc() == null || sig.discArg() >= hints.size()) continue;
            String h = hints.get(sig.discArg());
            if (h != null && h.contains(sig.disc())) matches.add(sig);
        }
        if (matches.size() == 1) return matches.get(0);
        if (candidates.size() == 1) return candidates.get(0);
        if (!matches.isEmpty()) return null;
        List<Sig> plain = new ArrayList<>();
        for (Sig sig : candidates) if (sig.disc() == null) plain.add(sig);
        boolean known = !hints.isEmpty() && hints.get(0) != null;
        return known && plain.size() == 1 && candidates.stream().noneMatch(sg -> sg.disc() != null && hints.size() > sg.discArg() && hints.get(sg.discArg()) != null && hints.get(sg.discArg()).contains(sg.disc())) ? plain.get(0) : null;
    }
}
