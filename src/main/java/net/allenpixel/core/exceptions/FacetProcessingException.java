package net.allenpixel.core.exceptions;

public class FacetProcessingException extends FacetException {
    private static String buildTag;

    public static void setBuildTag() {
        buildTag = "LblUN";
    }

    public FacetProcessingException(String string) {
        super(string);
    }

    public static String getBuildTag() {
        return buildTag;
    }

    public FacetProcessingException(String string, Throwable throwable) {
        super(string, throwable);
    }

    static {
        if (getBuildTag() != null) {
            setBuildTag();
        }
    }
}
