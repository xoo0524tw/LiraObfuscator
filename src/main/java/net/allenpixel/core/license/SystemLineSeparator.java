package net.allenpixel.core.license;

public abstract class SystemLineSeparator {
    static {
        System.getProperty("line.separator", "\n");
    }
}
