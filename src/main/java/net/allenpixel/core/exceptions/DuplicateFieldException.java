package net.allenpixel.core.exceptions;

public class DuplicateFieldException extends FacetProcessingException {
    public DuplicateFieldException() {
        super("The class already has a field with this name and type");
    }
}
