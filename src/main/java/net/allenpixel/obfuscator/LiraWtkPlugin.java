package net.allenpixel.obfuscator;

import com.sun.kvem.environment.Obfuscator;
import net.allenpixel.obfuscator.core.engine.WtkPluginConstants;
import net.allenpixel.obfuscator.core.engine.LiraApiBase;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.File;

public class LiraWtkPlugin extends WtkPluginConstants implements Obfuscator {
    public File jadFile;

    public void run(File file1, String string3, String string4, String string, String string1, String string2, String string5) {
        try {
            LiraApiBase.run(this.jadFile, string, file1, string2, string1);
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public void createScriptFile(File file1, File file2) {
        this.jadFile = file1;
        if (this.jadFile == null) {
            throw new IllegalArgumentException("Lira: Null JAD file.");
        }

        if (!this.jadFile.exists()) {
            throw new IllegalArgumentException("Lira: JAD file '" + this.jadFile.getAbsolutePath() + "' does not exist.");
        }
    }
}
