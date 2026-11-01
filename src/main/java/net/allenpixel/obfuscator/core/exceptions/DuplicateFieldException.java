package net.allenpixel.obfuscator.core.exceptions;

public class DuplicateFieldException extends LiraProcessingException {
    public DuplicateFieldException() {
        super("The class already has a field with this name and type");
    }
}
