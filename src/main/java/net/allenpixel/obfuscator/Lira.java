package net.allenpixel.obfuscator;

import net.allenpixel.obfuscator.core.archive.LiraFileUtils;
import net.allenpixel.obfuscator.core.config.HiddenOptionFlags;
import net.allenpixel.obfuscator.core.config.SystemPropertiesFileLoader;
import net.allenpixel.obfuscator.core.engine.StartupErrorMessages;
import net.allenpixel.obfuscator.core.engine.LiraApiBase;
import net.allenpixel.obfuscator.core.exceptions.CorruptHierarchyException;
import net.allenpixel.obfuscator.core.util.JavaRuntimeVersion;
import net.allenpixel.obfuscator.core.util.ObservableHolder;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

public class Lira extends LiraApiBase {
    public static void main(String[] stringArray) {
        if (stringArray.length == 1 && "--help".equals(stringArray[0])) {
            System.out.println("Lira " + Lira.class.getPackage().getImplementationVersion());
            System.out.println("Usage: java -jar lira.jar [frontend] [options] [script.lira]");
            System.out.println("       java -jar lira.jar protect --in input.jar --out output.jar [options]");
            System.out.println("Frontend help: -?; VM/Native help: protect --help");
            return;
        }
        if (stringArray.length > 0 && "protect".equals(stringArray[0])) {
            try {
                net.allenpixel.obfuscator.nativetool.Main.main(
                        java.util.Arrays.copyOfRange(stringArray, 1, stringArray.length));
            } catch (Exception failure) {
                failure.printStackTrace(System.err);
                System.exit(1);
            }
            return;
        }
        // "frontend" explicitly selects scripts whose filename is a command token.
        if (stringArray.length > 0 && "frontend".equals(stringArray[0])) {
            stringArray = java.util.Arrays.copyOfRange(stringArray, 1, stringArray.length);
        }
        try {
            boolean bl;
            Object object;
            Object object2;
            block24:
            {
                block23:
                {
                    block21:
                    {
                        block22:
                        {
                            SystemPropertiesFileLoader.loadSystemProperties();
                            if (!HiddenOptionFlags.DEBUG_REDIRECT_OUT) break block23;
                            object2 = null;
                            try {
                                object = new File(LiraFileUtils.USER_DIR_FILE, "RedirectedOut_" + System.currentTimeMillis() + ".txt");
                                System.out.println("REDIRECTING System.out to '" + ((File) object).getAbsolutePath() + "'" + '\u0007');
                                object2 = new PrintStream(new BufferedOutputStream(new FileOutputStream((File) object), 4096), true);
                                LiraApiBase.savedStdout = System.out;
                                System.setOut((PrintStream) object2);
                                ((PrintStream) object2).close();
                            } catch (IOException iOException) {
                                System.setOut(LiraApiBase.savedStdout);
                                iOException.printStackTrace();
                                System.exit(1);
                                break block21;
                            } finally {
                                if (object2 != null) {
                                    ((PrintStream) object2).close();
                                }
                                break block22;
                            }


                        }
                        bl = HiddenOptionFlags.TEST_JVM_VERSION;
                        break block24;
                    }


                }
                bl = HiddenOptionFlags.TEST_JVM_VERSION;
            }
            if (bl && JavaRuntimeVersion.getRuntimeClassMajorVersion() < 61) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + StartupErrorMessages.JVM_VERSION_ERROR + StartupErrorMessages.LINE_SEPARATOR);
                System.exit(1);
            }
            try {
                Class.forName("java.security.MessageDigest");
            } catch (ClassNotFoundException classNotFoundException) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + StartupErrorMessages.MESSAGE_DIGEST_MISSING_ERROR + StartupErrorMessages.LINE_SEPARATOR);
                System.exit(1);
            }
            object2 = new ObservableHolder();
            try {
                object = new Class[]{String[].class, ObservableHolder.class};
                Constructor<?> constructor = Class.forName(LiraUtils.getEngineClassName()).getConstructor((Class<?>[]) object);
                Object[] objectArray = new Object[]{stringArray, object2};
                constructor.newInstance(objectArray);
            } catch (InstantiationException instantiationException) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (A). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                System.exit(1);
            } catch (IllegalAccessException illegalAccessException) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (B). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                System.exit(1);
            } catch (NoClassDefFoundError noClassDefFoundError) {
                PrintStream printStream;
                String string;
                block27:
                {
                    block26:
                    {
                        block25:
                        {
                            string = System.getProperty("java.class.path");
                            if (string == null) break block25;
                            if (string.indexOf("lira.jar") == -1) break block26;
                            if (LiraApiBase.isLiraJarInClasspath(string)) {
                                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (C). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                                printStream = System.err;
                            } else {
                                System.err.println("Startup Error. (lira.jar not found where specified by classpath)");
                                printStream = System.err;
                            }
                            break block27;
                        }
                        System.err.println("Startup Error. (Check that lira.jar is in classpath) (2)");
                        printStream = System.err;
                        break block27;
                    }
                    System.err.println("Startup Error. (Check that lira.jar is in classpath) (1)");
                    printStream = System.err;
                }
                printStream.println("Classpath is: \"" + string + "\"");
                System.exit(1);
            } catch (InvocationTargetException invocationTargetException) {
                Throwable throwable;
                block29:
                {
                    block30:
                    {
                        {
                            throwable = invocationTargetException.getTargetException();
                            if (!(throwable instanceof CorruptHierarchyException)) break block29;
                            PrintWriter printWriter = (PrintWriter) ((ObservableHolder) object2).getValue();
                            System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (D). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                            System.err.println(StartupErrorMessages.LINE_SEPARATOR + throwable.getMessage() + StartupErrorMessages.LINE_SEPARATOR);
                            printWriter.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (D). Please report the problem to " + "AllenPixel");
                            printWriter.println(StartupErrorMessages.LINE_SEPARATOR + throwable.getMessage() + StartupErrorMessages.LINE_SEPARATOR);
                            Throwable throwable2 = throwable.getCause();
                            if (throwable2 == null) break block30;
                            throwable2.printStackTrace(printWriter);
                            break block30;
                        }
                    }
                    System.exit(1);
                }
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (D). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                LiraApiBase.printTrimmedStackTrace(throwable, (PrintWriter) ((ObservableHolder) object2).getValue());
                System.exit(1);
            } catch (NoSuchMethodException noSuchMethodException) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (E). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                System.exit(1);
            } catch (Throwable throwable) {
                System.err.println(StartupErrorMessages.LINE_SEPARATOR + "Unexpected Error (G). Please report the problem to " + "AllenPixel" + StartupErrorMessages.LINE_SEPARATOR);
                LiraApiBase.printTrimmedStackTrace(throwable, (PrintWriter) ((ObservableHolder) object2).getValue());
                System.exit(1);
            }
            return;
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    private Lira() {
    }
}
