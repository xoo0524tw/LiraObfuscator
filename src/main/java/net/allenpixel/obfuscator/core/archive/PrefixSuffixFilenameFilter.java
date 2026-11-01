package net.allenpixel.obfuscator.core.archive;

import java.io.File;
import java.io.FilenameFilter;

public class PrefixSuffixFilenameFilter implements FilenameFilter {
    public String prefix = "Lira";
    public String suffix = ".tmp";

    @Override
    public boolean accept(File file1, String string) {
        return new File(file1, string).isDirectory() ? false : string.startsWith(this.prefix) && string.endsWith(this.suffix);
    }
}
