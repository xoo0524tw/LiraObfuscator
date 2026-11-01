package net.allenpixel.obfuscator.core.exceptions;

public class LiraRuntimeException extends RuntimeException {
    public LiraRuntimeException(String string) {
        super(string);
    }

    public LiraRuntimeException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
