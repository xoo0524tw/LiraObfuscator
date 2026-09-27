package net.allenpixel.core.xml;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface DescriptorMatcher {
    boolean matchesDescriptor(String string) throws FacetException, IOException;
}
