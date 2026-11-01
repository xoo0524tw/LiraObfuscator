package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.archive.LiraFileUtils;

import java.io.File;

public class JadXmlFileFilter extends LiraFileFilter {
    public static String description = "Folders, archives, 'jad' & 'xml' files";

    @Override
    public boolean accept(File file1) {
        String string = file1.getName().toLowerCase();
        if (file1.isDirectory()) {
            return true;
        } else if (LiraFileUtils.isKnownArchiveName(file1.getName())) {
            return true;
        } else {
            return string.endsWith(".jad") ? true : LiraFileUtils.isXmlFileName(string);
        }
    }

    @Override
    public String getDescription() {
        return description;
    }
}
