package net.allenpixel.obfuscator.nativetool;

import java.nio.file.Path;
import java.util.List;

/** Published paths, or discovery candidates with null paths when no output was requested. */
public record ProtectionResult(Path output, Path report, Path workDirectory, List<String> candidates) {
    public ProtectionResult {
        candidates = List.copyOf(candidates);
    }
}
