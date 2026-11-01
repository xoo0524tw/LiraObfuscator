package net.allenpixel.obfuscator.core.exceptions;

public class LiraException extends Exception {
    private static String buildTag;

    public LiraException(String string) {
        super(string);
    }

    public static String getBuildTag_String() {
        return buildTag;
    }

    public LiraException(String string, Throwable throwable) {
        super(string, throwable);
    }

    public static void setBuildTag_v() {
        buildTag = "f18Lpc";
    }

    static {
        if (getBuildTag_String() == null) {
            setBuildTag_v();
        }
    }
}
