package net.allenpixel.core.obfuscator.references;

import net.allenpixel.core.exceptions.FacetProcessingException;

public class ReferenceObfuscationException extends FacetProcessingException {
    public ReferenceObfuscationException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
