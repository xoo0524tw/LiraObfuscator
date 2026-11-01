package net.allenpixel.obfuscator.core.ui.component;

import java.io.File;

public class AllFilesFilter extends LiraFileFilter {
    public static String description = "All files (\"*.*\")";

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public boolean accept(File file1) {
        return true;
    }
}
