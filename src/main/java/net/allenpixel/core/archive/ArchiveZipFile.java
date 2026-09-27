package net.allenpixel.core.archive;

import net.allenpixel.core.util.FacetUtils;

import java.io.File;
import java.io.IOException;
import java.util.zip.ZipFile;

public class ArchiveZipFile extends ZipFile {
    public ArchiveZipFile(File file1) throws IOException {
        super(file1);
    }

    public ArchiveZipFile(String string) throws IOException {
        super(string);
    }

    @Override
    public void close() {
        try {
            super.close();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
