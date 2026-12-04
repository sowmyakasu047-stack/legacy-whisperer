package dev.legacywhisperer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.legacywhisperer.analysis.ClassInfo;
import dev.legacywhisperer.analysis.CodeAnalyzer;
import dev.legacywhisperer.analysis.ProjectMap;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Two classes called Order live in different packages; every user must be linked to the right one. */
class DuplicateNamesTest {

    @TempDir
    Path dir;

    private ProjectMap map;

    private void write(String path, String code) throws Exception {
        Path file = dir.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, code);
    }

    @BeforeEach
    void setUp() throws Exception {
        write("com/a/Order.java", "package com.a; public class Order {}");
        write("com/b/Order.java", "package com.b; public class Order {}");
        // same package as com.a.Order
        write("com/a/Shop.java", "package com.a; public class Shop { Order o; }");
        // single import of com.a.Order, even though com.b has its own Order
        write("com/b/Billing.java", "package com.b; import com.a.Order; public class Billing { Order o; }");
        // same package as com.b.Order
        write("com/b/Local.java", "package com.b; public class Local { Order o; }");
        // wildcard import of com.b
        write("com/c/Report.java", "package com.c; import com.b.*; public class Report { Order o; }");
        // name written out in full
        write("com/d/Direct.java", "package com.d; public class Direct { com.a.Order o; }");
        // no import, different package: cannot be told, so no link is invented
        write("com/e/Lost.java", "package com.e; public class Lost { Order o; }");
        map = new CodeAnalyzer().analyze(dir);
    }

    private ClassInfo cls(String name) {
        return map.classes().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void clashingClassesAreShownByFullNameAndTheRestKeepTheirNames() {
        assertThat(map.classes()).extracting(ClassInfo::name).containsExactlyInAnyOrder(
                "com.a.Order", "com.b.Order", "Shop", "Billing", "Local", "Report", "Direct", "Lost");
        assertThat(map.classCount()).isEqualTo(8);
    }

    @Test
    void everyUserIsLinkedToTheRightOrder() {
        assertThat(cls("Shop").dependsOn()).containsExactly("com.a.Order");
        assertThat(cls("Billing").dependsOn()).containsExactly("com.a.Order");
        assertThat(cls("Direct").dependsOn()).containsExactly("com.a.Order");
        assertThat(cls("Local").dependsOn()).containsExactly("com.b.Order");
        assertThat(cls("Report").dependsOn()).containsExactly("com.b.Order");
    }

    @Test
    void anUnsettledReferenceIsLeftOut() {
        assertThat(cls("Lost").dependsOn()).isEmpty();
    }

    @Test
    void usedByIsKeptPerClass() {
        assertThat(map.usedBy().get("com.a.Order")).containsExactlyInAnyOrder("Shop", "Billing", "Direct");
        assertThat(map.usedBy().get("com.b.Order")).containsExactlyInAnyOrder("Local", "Report");
    }

    @Test
    void bothOrdersAreMigratedFirstAndTheirUsersAfter() {
        assertThat(map.migrationWaves()).hasSize(2);
        assertThat(map.migrationWaves().get(0)).containsExactlyInAnyOrder("com.a.Order", "com.b.Order", "Lost");
        assertThat(map.migrationWaves().get(1))
                .containsExactlyInAnyOrder("Shop", "Billing", "Local", "Report", "Direct");
    }
}
