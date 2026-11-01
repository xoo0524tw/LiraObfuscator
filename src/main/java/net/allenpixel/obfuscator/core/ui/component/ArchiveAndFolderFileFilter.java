package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.archive.LiraFileUtils;

import java.io.File;

public class ArchiveAndFolderFileFilter extends LiraFileFilter {
    public static String description = "Folders and Java archive files";

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public boolean accept(File file1) {
        return file1.isDirectory() ? true : LiraFileUtils.isKnownArchiveName(file1.getName());
    }
}
