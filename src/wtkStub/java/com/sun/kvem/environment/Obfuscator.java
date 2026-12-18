package com.sun.kvem.environment;

import java.io.File;

/**
 * Compile-time stub for the Wireless Toolkit (WTK) obfuscator plugin SPI.
 * Provided by the host WTK runtime when {@code LiraWtkPlugin} is loaded externally.
 */
public interface Obfuscator {
    void createScriptFile(File jadFile, File scriptFile);

    void run(
            File outputJar,
            String wtkBinDir,
            String projectName,
            String jarPath,
            String classpath,
            String arg5,
            String arg6);
}
