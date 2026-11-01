package net.allenpixel.obfuscator.core.archive;

import net.allenpixel.obfuscator.core.util.LiraUtils;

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
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
