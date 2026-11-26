package net.allenpixel.obfuscator.nativetool.compile;

import java.util.ArrayList;
import java.util.List;

/**
 * Compiler optimization profile for native C11 artifacts (--native-opt-profile).
 * Each profile keeps -std=c11, -fvisibility=hidden, and symbol stripping active.
 */
public enum NativeOptProfile {
    BALANCED("balanced"),
    SPEED("speed"),
    SIZE("size");

    private final String label;

    NativeOptProfile(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static NativeOptProfile fromOption(String value) {
        if ("balanced".equals(value)) return BALANCED;
        if ("speed".equals(value)) return SPEED;
        if ("size".equals(value)) return SIZE;
        throw new IllegalArgumentException(
                "--native-opt-profile must be balanced, speed or size: " + value);
    }

    public List<String> compilerFlags(boolean windows, boolean mac) {
        List<String> flags = new ArrayList<>();
        switch (this) {
            case SPEED:
                flags.add("-O3");
                flags.add("-funroll-loops");
                break;
            case SIZE:
                flags.add("-Os");
                flags.add("-ffunction-sections");
                flags.add("-fdata-sections");
                break;
            case BALANCED:
            default:
                flags.add("-O2");
                break;
        }
        flags.add("-std=c11");
        flags.add("-fvisibility=hidden");
        flags.add(mac ? "-Wl,-x" : "-Wl,-s");
        if (this == SIZE) {
            flags.add(mac ? "-Wl,-dead_strip" : "-Wl,--gc-sections");
        }
        if (!windows) flags.add("-fPIC");
        return flags;
    }
}
