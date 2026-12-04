package dev.legacywhisperer.analysis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Knows every top-level type in the project and works out which one a name in the code refers to.
 *
 * <p>Two classes can share a simple name ({@code com.a.Order} and {@code com.b.Order}). Each class gets a
 * unique label: its simple name when that is unique in the project, otherwise its fully qualified name.
 * References are resolved with Java's own order of precedence: the name written out in full, then a
 * single-type import, then the same package, then an on-demand ({@code import x.y.*}) import. A reference
 * that none of these settle is left unresolved rather than guessed, so it cannot create a false dependency.
 */
public final class TypeIndex {

    /**
     * One declared type.
     *
     * @param singleImports   fully qualified names from {@code import a.b.C;} lines
     * @param wildcardImports packages from {@code import a.b.*;} lines
     */
    public record Decl(String file, String pkg, String simple,
                       List<String> singleImports, List<String> wildcardImports) {

        public String fqn() {
            return pkg.isEmpty() ? simple : pkg + "." + simple;
        }
    }

    private final Map<String, List<Decl>> bySimpleName = new HashMap<>();
    private final Map<Decl, String> labels = new IdentityHashMap<>();

    public TypeIndex(List<Decl> decls) {
        Map<String, Integer> fqnCount = new HashMap<>();
        for (Decl d : decls) {
            bySimpleName.computeIfAbsent(d.simple(), k -> new ArrayList<>()).add(d);
            fqnCount.merge(d.fqn(), 1, Integer::sum);
        }
        for (Decl d : decls) {
            String label;
            if (bySimpleName.get(d.simple()).size() == 1) {
                label = d.simple();
            } else if (fqnCount.get(d.fqn()) == 1) {
                label = d.fqn();
            } else {
                // The very same class declared in two files (a backup copy, two source roots).
                label = d.fqn() + " (" + d.file() + ")";
            }
            labels.put(d, label);
        }
    }

    /** The unique name shown for this class everywhere in the report. */
    public String label(Decl d) {
        return labels.get(d);
    }

    /**
     * Which class does {@code simple} mean inside {@code from}?
     *
     * @param qualifier the part written before the name, e.g. {@code com.a} in {@code com.a.Order}; may be null
     */
    public Optional<Decl> resolve(Decl from, String simple, String qualifier) {
        List<Decl> candidates = bySimpleName.getOrDefault(simple, List.of());
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        if (candidates.size() == 1) {
            Decl only = candidates.get(0);
            // "import java.util.Date;" hides a project class that is also called Date.
            boolean shadowed = from.singleImports().stream()
                    .anyMatch(i -> i.endsWith("." + simple) && !i.equals(only.fqn()));
            return shadowed ? Optional.empty() : Optional.of(only);
        }

        List<Decl> hit = new ArrayList<>();
        if (qualifier != null) {
            hit = filter(candidates, d -> d.fqn().equals(qualifier + "." + simple));
        }
        if (hit.isEmpty()) {
            hit = filter(candidates, d -> from.singleImports().contains(d.fqn()));
        }
        if (hit.isEmpty()) {
            hit = filter(candidates, d -> d.pkg().equals(from.pkg()));
        }
        if (hit.isEmpty()) {
            hit = filter(candidates, d -> from.wildcardImports().contains(d.pkg()));
        }
        // Exactly one match settles it. Several (the same class twice) or none means we cannot tell.
        return hit.size() == 1 ? Optional.of(hit.get(0)) : Optional.empty();
    }

    private static List<Decl> filter(List<Decl> in, Predicate<Decl> keep) {
        return in.stream().filter(keep).toList();
    }
}
