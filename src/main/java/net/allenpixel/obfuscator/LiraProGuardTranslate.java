package net.allenpixel.obfuscator;

import net.allenpixel.obfuscator.core.archive.TempFileManager;
import net.allenpixel.obfuscator.core.archive.LiraFileUtils;
import net.allenpixel.obfuscator.core.proguard.ProGuardInputTranslator;
import net.allenpixel.obfuscator.core.proguard.ProGuardTranslateConstants;
import net.allenpixel.obfuscator.core.util.ObservableHolder;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.File;
import java.io.PrintStream;
import java.util.Properties;

public class LiraProGuardTranslate extends ProGuardTranslateConstants {
    public static void main(String[] strings) {
        try {
            if (strings.length != 2) {
                System.out.println("Usage: java net.allenpixel.obfuscator.LiraProGuardTranslate <proguardConfigFileName> <outputFileName>");
                System.exit(1);
            }

            File file1 = new File(strings[0]);
            File file2 = new File(strings[1]);
            PrintStream printStream;
            if (file1.exists()) {
                if (!file1.isDirectory()) {
                    if (file2.isDirectory()) {
                        System.out.println("File '" + file2.getAbsolutePath() + "' is a directory");
                        return;
                    }

                    String string = ProGuardInputTranslator.translateToLiraScript(LiraFileUtils.readFileAsString(file1), new Properties());
                    ObservableHolder observableHolder = new ObservableHolder();
                    LiraFileUtils.writeStringToFile(string, file2, observableHolder);
                    if (observableHolder.isValueNull()) {
                        System.out.println("Translated contents of '" + file1.getAbsolutePath() + "' written to '" + file2.getAbsolutePath() + "'");
                    } else {
                        System.out.println("ERROR: '" + (String) observableHolder.getValue() + "'");
                    }

                    return;
                }

                printStream = System.out;
            } else {
                printStream = System.out;
            }

            printStream.println("File '" + file1.getAbsolutePath() + "' doesn't exist or is a directory");
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public void close() {
        TempFileManager.deleteStaleTempFiles();
    }

    public String getTranslatedStackTrace(String string) {
        try {
            return ProGuardInputTranslator.translateToLiraScript(string, new Properties());
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
