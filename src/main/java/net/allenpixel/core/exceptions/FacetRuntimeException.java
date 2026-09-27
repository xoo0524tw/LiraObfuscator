package net.allenpixel.core.exceptions;

public class FacetRuntimeException extends RuntimeException {
    public FacetRuntimeException(String string) {
        super(string);
    }

    public FacetRuntimeException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
