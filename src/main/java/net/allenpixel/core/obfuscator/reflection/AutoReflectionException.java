package net.allenpixel.core.obfuscator.reflection;

import net.allenpixel.core.exceptions.FacetProcessingException;

public class AutoReflectionException extends FacetProcessingException {
    public AutoReflectionException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
