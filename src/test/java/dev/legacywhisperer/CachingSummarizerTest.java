package dev.legacywhisperer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.legacywhisperer.ai.CachingSummarizer;
import dev.legacywhisperer.ai.ClaudeSummarizer;
import dev.legacywhisperer.ai.OfflineSummarizer;
import dev.legacywhisperer.ai.Summarizer;
import dev.legacywhisperer.ai.Summarizers;
import dev.legacywhisperer.analysis.ClassInfo;
import dev.legacywhisperer.analysis.CodeAnalyzer;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CachingSummarizerTest {

    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicBoolean failing = new AtomicBoolean();

    private final Summarizer fake = new Summarizer() {
        @Override
        public String name() {
            return "fake";
        }

        @Override
        public String summarize(ClassInfo cls, List<String> usedBy, String source) {
            calls.incrementAndGet();
            return failing.get()
                    ? "offline text\n\n_AI call failed; " + ClaudeSummarizer.FALLBACK_MARKER + "._"
                    : "AI summary of " + cls.name();
        }
    };

    private static ClassInfo order() throws Exception {
        return new CodeAnalyzer().analyze(Path.of("sample-legacy")).classes().stream()
                .filter(c -> c.name().equals("Order")).findFirst().orElseThrow();
    }

    @Test
    void secondCallForTheSameInputComesFromDisk(@TempDir Path dir) throws Exception {
        var cache = new CachingSummarizer(fake, dir);
        cache.summarize(order(), List.of("OrderDao"), "class Order {}");
        String again = cache.summarize(order(), List.of("OrderDao"), "class Order {}");

        assertThat(again).isEqualTo("AI summary of Order");
        assertThat(calls).hasValue(1);
    }

    @Test
    void changedSourceOrUsersMissTheCache(@TempDir Path dir) throws Exception {
        var cache = new CachingSummarizer(fake, dir);
        cache.summarize(order(), List.of(), "v1");
        cache.summarize(order(), List.of(), "v2");
        cache.summarize(order(), List.of("X"), "v1");
        assertThat(calls).hasValue(3);
    }

    @Test
    void failedAiCallsAreNeverStored(@TempDir Path dir) throws Exception {
        failing.set(true);
        var cache = new CachingSummarizer(fake, dir);
        cache.summarize(order(), List.of(), "src");
        cache.summarize(order(), List.of(), "src");
        assertThat(calls).hasValue(2);
    }

    @Test
    void onlyAiSummarizersGetWrapped(@TempDir Path dir) {
        assertThat(Summarizers.cached(new OfflineSummarizer(), dir)).isInstanceOf(OfflineSummarizer.class);
        assertThat(Summarizers.cached(fake, dir)).isInstanceOf(CachingSummarizer.class);
    }
}
