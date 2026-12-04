package dev.legacywhisperer.ai;

import dev.legacywhisperer.analysis.ClassInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Remembers summaries on disk so re-running on an unchanged class costs nothing.
 *
 * <p>The key is a SHA-256 of everything that goes into the summary: the engine name (which includes the
 * model), the prompt version, the class facts (dependencies, risks, methods), who uses it, and the source.
 * Change any of them and the entry is simply not found. Failed AI calls (which fall back to the offline
 * text) are never stored, so one bad network moment cannot stick.
 */
public class CachingSummarizer implements Summarizer {

    /** Bump when the prompt in {@link ClaudeSummarizer} changes, so old summaries are not reused. */
    static final String PROMPT_VERSION = "1";

    private final Summarizer delegate;
    private final Path dir;

    public CachingSummarizer(Summarizer delegate, Path dir) {
        this.delegate = delegate;
        this.dir = dir;
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public String summarize(ClassInfo cls, List<String> usedBy, String source) {
        Path entry = dir.resolve(key(cls, usedBy, source) + ".md");
        try {
            if (Files.isRegularFile(entry)) {
                return Files.readString(entry, StandardCharsets.UTF_8);
            }
        } catch (IOException ignored) {
            // unreadable entry: fall through and regenerate it
        }

        String summary = delegate.summarize(cls, usedBy, source);
        if (!summary.contains(ClaudeSummarizer.FALLBACK_MARKER)) {
            store(entry, summary);
        }
        return summary;
    }

    private void store(Path entry, String summary) {
        try {
            Files.createDirectories(dir);
            // Write then rename, so a parallel run never reads a half-written file.
            Path tmp = Files.createTempFile(dir, "tmp-", ".part");
            Files.writeString(tmp, summary, StandardCharsets.UTF_8);
            Files.move(tmp, entry, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // a cache that cannot be written is only a missed optimisation
        }
    }

    private String key(ClassInfo cls, List<String> usedBy, String source) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            // A record's toString lists every component, so any change to the analysis changes the key.
            String material = String.join("\u0000", delegate.name(), PROMPT_VERSION, cls.toString(),
                    String.valueOf(usedBy), source);
            return HexFormat.of().formatHex(sha.digest(material.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 is required on every JVM
        }
    }
}
