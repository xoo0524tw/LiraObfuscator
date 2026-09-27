package net.allenpixel.core.license;

import net.allenpixel.core.exceptions.FacetRuntimeException;

public class EvaluationExpiredException extends FacetRuntimeException {
    public EvaluationExpiredException(String string) {
        super(string);
    }
}
