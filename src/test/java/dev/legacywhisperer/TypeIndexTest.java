package dev.legacywhisperer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.legacywhisperer.analysis.TypeIndex;
import dev.legacywhisperer.analysis.TypeIndex.Decl;
import java.util.List;
import org.junit.jupiter.api.Test;

class TypeIndexTest {

    private static Decl decl(String pkg, String simple, List<String> single, List<String> wildcard) {
        return new Decl(pkg.replace('.', '/') + "/" + simple + ".java", pkg, simple, single, wildcard);
    }

    private static Decl decl(String pkg, String simple) {
        return decl(pkg, simple, List.of(), List.of());
    }

    @Test
    void uniqueNamesKeepTheirSimpleName() {
        Decl order = decl("com.a", "Order");
        var index = new TypeIndex(List.of(order, decl("com.a", "Shop")));
        assertThat(index.label(order)).isEqualTo("Order");
    }

    @Test
    void clashingNamesAreShownWithTheirPackage() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        var index = new TypeIndex(List.of(a, b));
        assertThat(index.label(a)).isEqualTo("com.a.Order");
        assertThat(index.label(b)).isEqualTo("com.b.Order");
    }

    @Test
    void theSameClassDeclaredInTwoFilesStillGetsDifferentLabels() {
        Decl one = new Decl("src/Order.java", "com.a", "Order", List.of(), List.of());
        Decl copy = new Decl("backup/Order.java", "com.a", "Order", List.of(), List.of());
        var index = new TypeIndex(List.of(one, copy));
        assertThat(index.label(one)).isNotEqualTo(index.label(copy));
        assertThat(index.label(one)).contains("src/Order.java");
    }

    @Test
    void aNameWrittenOutInFullWins() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        Decl user = decl("com.b", "User");
        var index = new TypeIndex(List.of(a, b, user));
        assertThat(index.resolve(user, "Order", "com.a")).contains(a);
    }

    @Test
    void aSingleImportBeatsTheSamePackage() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        Decl user = decl("com.b", "User", List.of("com.a.Order"), List.of());
        var index = new TypeIndex(List.of(a, b, user));
        assertThat(index.resolve(user, "Order", null)).contains(a);
    }

    @Test
    void theSamePackageBeatsAWildcardImport() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        Decl user = decl("com.b", "User", List.of(), List.of("com.a"));
        var index = new TypeIndex(List.of(a, b, user));
        assertThat(index.resolve(user, "Order", null)).contains(b);
    }

    @Test
    void aWildcardImportSettlesItWhenNothingElseDoes() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        Decl user = decl("com.c", "User", List.of(), List.of("com.b"));
        var index = new TypeIndex(List.of(a, b, user));
        assertThat(index.resolve(user, "Order", null)).contains(b);
    }

    @Test
    void anUnsettledAmbiguousNameIsLeftOutInsteadOfGuessed() {
        Decl a = decl("com.a", "Order");
        Decl b = decl("com.b", "Order");
        Decl user = decl("com.c", "User");
        var index = new TypeIndex(List.of(a, b, user));
        assertThat(index.resolve(user, "Order", null)).isEmpty();
    }

    @Test
    void anImportOfALibraryClassHidesAProjectClassWithTheSameName() {
        Decl date = decl("com.a", "Date");
        Decl user = decl("com.a", "User", List.of("java.util.Date"), List.of());
        var index = new TypeIndex(List.of(date, user));
        assertThat(index.resolve(user, "Date", null)).isEmpty();
    }

    @Test
    void aUniqueNameResolvesEvenWithoutAnImport() {
        Decl order = decl("com.a", "Order");
        Decl user = decl("com.z", "User");
        var index = new TypeIndex(List.of(order, user));
        assertThat(index.resolve(user, "Order", null)).contains(order);
        assertThat(index.resolve(user, "Nothing", null)).isEmpty();
    }
}
