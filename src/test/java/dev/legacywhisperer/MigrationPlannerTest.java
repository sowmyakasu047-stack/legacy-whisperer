package dev.legacywhisperer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.legacywhisperer.analysis.MigrationPlanner;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class MigrationPlannerTest {

    private static Map<String, Set<String>> graph(String... edges) {
        Map<String, Set<String>> deps = new LinkedHashMap<>();
        for (String edge : edges) {
            String[] parts = edge.split(":");
            deps.computeIfAbsent(parts[0], k -> new TreeSet<>());
            if (parts.length > 1) {
                for (String d : parts[1].split(",")) {
                    deps.get(parts[0]).add(d);
                    deps.computeIfAbsent(d, k -> new TreeSet<>());
                }
            }
        }
        return deps;
    }

    @Test
    void ordersAnAcyclicGraphFromLeavesToEntryPoints() {
        var deps = graph("DbUtil", "Order", "OrderDao:DbUtil,Order", "PricingEngine:Order",
                "OrderServlet:Order,OrderDao,PricingEngine");
        assertThat(MigrationPlanner.waves(deps)).containsExactly(
                List.of("DbUtil", "Order"), List.of("OrderDao", "PricingEngine"), List.of("OrderServlet"));
        assertThat(MigrationPlanner.cycles(deps)).isEmpty();
    }

    @Test
    void groupsOnlyTheClassesInsideACycle() {
        // A and B depend on each other. C only depends on that cycle, so it gets its own later wave.
        var deps = graph("A:B", "B:A", "C:A", "D", "E:C,D");
        assertThat(MigrationPlanner.waves(deps)).containsExactly(
                List.of("A", "B", "D"), List.of("C"), List.of("E"));
        assertThat(MigrationPlanner.cycles(deps)).containsExactly(List.of("A", "B"));
    }

    @Test
    void reportsASelfDependencyAsACycle() {
        assertThat(MigrationPlanner.cycles(graph("S:S"))).containsExactly(List.of("S"));
    }

    @Test
    void survivesAVeryLongDependencyChain() {
        Map<String, Set<String>> deps = new LinkedHashMap<>();
        for (int i = 0; i < 20_000; i++) {
            deps.put("N" + i, i == 0 ? new TreeSet<>() : new TreeSet<>(Set.of("N" + (i - 1))));
        }
        assertThat(MigrationPlanner.waves(deps)).hasSize(20_000);
    }
}
