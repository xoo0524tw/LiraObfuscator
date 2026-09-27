package net.allenpixel.core.license;

import net.allenpixel.core.exceptions.FacetRuntimeException;

public class LicenseExpiredException extends FacetRuntimeException {
    public LicenseExpiredException(String string) {
        super(string);
    }
}
