package net.allenpixel.core.ui.component;

import net.allenpixel.core.archive.FacetFileUtils;

import java.io.File;

public class JadXmlFileFilter extends FacetFileFilter {
    public static String description = "Folders, archives, 'jad' & 'xml' files";

    @Override
    public boolean accept(File file1) {
        String string = file1.getName().toLowerCase();
        if (file1.isDirectory()) {
            return true;
        } else if (FacetFileUtils.isKnownArchiveName(file1.getName())) {
            return true;
        } else {
            return string.endsWith(".jad") ? true : FacetFileUtils.isXmlFileName(string);
        }
    }

    @Override
    public String getDescription() {
        return description;
    }
}
