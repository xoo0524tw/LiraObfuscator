package net.allenpixel.core.ui.component;

import net.allenpixel.core.archive.FacetFileUtils;

import java.io.File;

public class ArchiveAndFolderFileFilter extends FacetFileFilter {
    public static String description = "Folders and Java archive files";

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public boolean accept(File file1) {
        return file1.isDirectory() ? true : FacetFileUtils.isKnownArchiveName(file1.getName());
    }
}
