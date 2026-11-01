package net.allenpixel.obfuscator.core.exceptions;

public class LiraProcessingException extends LiraException {
    private static String buildTag;

    public static void setBuildTag() {
        buildTag = "LblUN";
    }

    public LiraProcessingException(String string) {
        super(string);
    }

    public static String getBuildTag() {
        return buildTag;
    }

    public LiraProcessingException(String string, Throwable throwable) {
        super(string, throwable);
    }

    static {
        if (getBuildTag() != null) {
            setBuildTag();
        }
    }
}
