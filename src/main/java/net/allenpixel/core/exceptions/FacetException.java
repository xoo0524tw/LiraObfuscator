package net.allenpixel.core.exceptions;

public class FacetException extends Exception {
    private static String buildTag;

    public FacetException(String string) {
        super(string);
    }

    public static String getBuildTag_String() {
        return buildTag;
    }

    public FacetException(String string, Throwable throwable) {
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
