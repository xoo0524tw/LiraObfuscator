package net.allenpixel.obfuscator.nativetool;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable backend options, using the CLI option names without their leading '--'. */
public final class ProtectionRequest {
    static final Set<String> OPTION_NAMES = Set.of("in", "out", "select", "native-vm-select", "mapping", "targets", "cc", "work", "merge",
            "vm-select", "vm-mapping", "vm-annotation", "vm-suggest", "vm-seed", "vm-no-shuffle", "vm-no-fold",
            "vm-nativeize-runtime", "vm-frame-mode", "vm-invoke-mode", "vm-field-mode",
            "native-mode", "native-seed", "native-envelope-seed", "native-opt-profile", "native-cache-dir",
            "policy", "report", "profile", "classpath");
    private static final Set<String> FLAGS = Set.of("vm-suggest", "vm-no-shuffle", "vm-no-fold", "vm-nativeize-runtime");
    private final Map<String, String> options;

    public ProtectionRequest(Map<String, String> options) {
        Map<String, String> copy = new LinkedHashMap<>(Objects.requireNonNull(options, "options"));
        copy.forEach((name, value) -> {
            if (name == null || !OPTION_NAMES.contains(name))
                throw new IllegalArgumentException("Invalid argument: " + name);
            Objects.requireNonNull(value, name);
            if (FLAGS.contains(name) && !"1".equals(value))
                throw new IllegalArgumentException("Flag requires value 1: " + name);
        });
        this.options = Collections.unmodifiableMap(copy);
    }

    public Map<String, String> options() {
        return options;
    }
}
