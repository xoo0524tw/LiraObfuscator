package net.allenpixel.obfuscator.core.obfuscator.references;

import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;

public class ReferenceObfuscationException extends LiraProcessingException {
    public ReferenceObfuscationException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
