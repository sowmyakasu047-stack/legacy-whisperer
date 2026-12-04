package dev.legacywhisperer.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Orders classes for migration: leaves first, entry points last.
 *
 * <p>Unlike a plain "peel off the leaves" loop, this finds strongly connected components (dependency
 * cycles) with Tarjan's algorithm first. A cycle becomes ONE node, so only the classes actually inside a
 * cycle are grouped together. Classes that merely depend on a cycle still get their own, later wave.
 */
public final class MigrationPlanner {

    private MigrationPlanner() {
    }

    /** @param deps class name to the names of the project classes it depends on */
    public static List<List<String>> waves(Map<String, Set<String>> deps) {
        // 1. Strongly connected components.
        Map<String, Integer> componentOf = new HashMap<>();
        List<List<String>> components = tarjan(deps, componentOf);

        // 2. Dependencies between components (the condensed graph is always acyclic).
        int n = components.size();
        List<Set<Integer>> needs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            needs.add(new HashSet<>());
        }
        for (var entry : deps.entrySet()) {
            int from = componentOf.get(entry.getKey());
            for (String dep : entry.getValue()) {
                Integer to = componentOf.get(dep);
                if (to != null && to != from) {
                    needs.get(from).add(to);
                }
            }
        }

        // 3. Wave number = 1 + the deepest wave among the components it needs.
        int[] level = new int[n];
        boolean[] seen = new boolean[n];
        for (int i = 0; i < n; i++) {
            levelOf(i, needs, level, seen);
        }
        int maxLevel = 0;
        for (int l : level) {
            maxLevel = Math.max(maxLevel, l);
        }
        List<TreeSet<String>> grouped = new ArrayList<>();
        for (int l = 0; l <= maxLevel; l++) {
            grouped.add(new TreeSet<>());
        }
        for (int i = 0; i < n; i++) {
            grouped.get(level[i]).addAll(components.get(i));
        }
        List<List<String>> result = new ArrayList<>();
        for (TreeSet<String> wave : grouped) {
            if (!wave.isEmpty()) {
                result.add(List.copyOf(wave));
            }
        }
        return result;
    }

    /** The groups of two or more classes that depend on each other, directly or indirectly. */
    public static List<List<String>> cycles(Map<String, Set<String>> deps) {
        List<List<String>> out = new ArrayList<>();
        for (List<String> c : tarjan(deps, new HashMap<>())) {
            boolean selfLoop = c.size() == 1 && deps.getOrDefault(c.get(0), Set.of()).contains(c.get(0));
            if (c.size() > 1 || selfLoop) {
                List<String> sorted = new ArrayList<>(c);
                Collections.sort(sorted);
                out.add(sorted);
            }
        }
        return out;
    }

    private static int levelOf(int node, List<Set<Integer>> needs, int[] level, boolean[] seen) {
        if (seen[node]) {
            return level[node];
        }
        int best = 0;
        for (int dep : needs.get(node)) {
            best = Math.max(best, levelOf(dep, needs, level, seen) + 1);
        }
        level[node] = best;
        seen[node] = true;
        return best;
    }

    /** Iterative Tarjan, so a very deep dependency chain cannot overflow the stack. */
    private static List<List<String>> tarjan(Map<String, Set<String>> deps,
                                             Map<String, Integer> componentOf) {
        // Include names that only appear as a dependency, so nothing is silently dropped.
        Set<String> nodes = new TreeSet<>(deps.keySet());
        deps.values().forEach(nodes::addAll);

        Map<String, Integer> index = new HashMap<>();
        Map<String, Integer> low = new HashMap<>();
        Set<String> onStack = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        List<List<String>> components = new ArrayList<>();
        int[] counter = {0};

        for (String root : nodes) {
            if (index.containsKey(root)) {
                continue;
            }
            Deque<String> work = new ArrayDeque<>();
            Map<String, java.util.Iterator<String>> iterators = new LinkedHashMap<>();
            work.push(root);
            while (!work.isEmpty()) {
                String v = work.peek();
                if (!index.containsKey(v)) {
                    index.put(v, counter[0]);
                    low.put(v, counter[0]);
                    counter[0]++;
                    stack.push(v);
                    onStack.add(v);
                    iterators.put(v, new TreeSet<>(deps.getOrDefault(v, Set.of())).iterator());
                }
                var it = iterators.get(v);
                if (it.hasNext()) {
                    String w = it.next();
                    if (!index.containsKey(w)) {
                        work.push(w);
                    } else if (onStack.contains(w)) {
                        low.put(v, Math.min(low.get(v), index.get(w)));
                    }
                } else {
                    work.pop();
                    if (!work.isEmpty()) {
                        String parent = work.peek();
                        low.put(parent, Math.min(low.get(parent), low.get(v)));
                    }
                    if (low.get(v).equals(index.get(v))) {
                        List<String> component = new ArrayList<>();
                        String w;
                        do {
                            w = stack.pop();
                            onStack.remove(w);
                            componentOf.put(w, components.size());
                            component.add(w);
                        } while (!w.equals(v));
                        components.add(component);
                    }
                }
            }
        }
        return components;
    }
}
