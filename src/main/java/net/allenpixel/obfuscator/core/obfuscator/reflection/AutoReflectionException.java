package net.allenpixel.obfuscator.core.obfuscator.reflection;

import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;

public class AutoReflectionException extends LiraProcessingException {
    public AutoReflectionException(String string, Throwable throwable) {
        super(string, throwable);
    }
}
