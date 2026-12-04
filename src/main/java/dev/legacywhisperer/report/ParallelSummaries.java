package dev.legacywhisperer.report;

import dev.legacywhisperer.ai.Summarizer;
import dev.legacywhisperer.analysis.ClassInfo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Function;

/**
 * Summarizes classes concurrently, but never more than {@code maxParallel} at a time, so a 500-class
 * project does not take 500 sequential API round trips or trip the API rate limit.
 * The result keeps the order of the input list.
 */
final class ParallelSummaries {

    private ParallelSummaries() {
    }

    static Map<String, String> run(List<ClassInfo> classes,
                                   Map<String, List<String>> usedBy,
                                   Function<ClassInfo, String> sourceOf,
                                   Summarizer summarizer,
                                   int maxParallel) {
        Semaphore permits = new Semaphore(Math.max(1, maxParallel));
        Map<String, Future<String>> pending = new LinkedHashMap<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (ClassInfo c : classes) {
                String source = sourceOf.apply(c); // read on the caller's thread: IO errors surface cleanly
                List<String> users = usedBy.getOrDefault(c.name(), List.of());
                pending.put(c.name(), executor.submit(() -> {
                    permits.acquire();
                    try {
                        return summarizer.summarize(c, users, source);
                    } finally {
                        permits.release();
                    }
                }));
            }

            Map<String, String> done = new LinkedHashMap<>();
            for (var entry : pending.entrySet()) {
                done.put(entry.getKey(), await(entry.getValue()));
            }
            return done;
        }
    }

    private static String await(Future<String> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while summarizing", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException(e.getCause());
        }
    }
}
