package dev.legacywhisperer.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Keeps API callers inside one base folder, so the endpoint cannot be used to read arbitrary files. */
@Component
public class Workspace {

    private final Path base;

    public Workspace(@Value("${whisperer.workspace:.}") String base) throws IOException {
        this.base = Path.of(base).toRealPath();
    }

    /** Resolves a folder relative to the workspace, or throws IllegalArgumentException. */
    public Path resolve(String relative) {
        if (relative == null || relative.isBlank()) {
            throw new IllegalArgumentException("path is required");
        }
        // Check "outside" BEFORE touching the disk, so the answer is the same whether or not the target
        // exists (on Windows "/etc" does not exist, on Linux it does) and the error never hints at it.
        Path candidate;
        try {
            candidate = base.resolve(relative).normalize();
        } catch (RuntimeException e) { // e.g. InvalidPathException for illegal characters
            throw new IllegalArgumentException("folder not found inside the workspace");
        }
        if (!candidate.startsWith(base)) {
            throw new IllegalArgumentException("path is outside the workspace");
        }
        Path resolved;
        try {
            resolved = candidate.toRealPath();
        } catch (IOException e) {
            throw new IllegalArgumentException("folder not found inside the workspace");
        }
        if (!resolved.startsWith(base)) { // a symlink inside the workspace that points outside
            throw new IllegalArgumentException("path is outside the workspace");
        }
        if (!Files.isDirectory(resolved)) {
            throw new IllegalArgumentException("path is not a folder");
        }
        return resolved;
    }
}