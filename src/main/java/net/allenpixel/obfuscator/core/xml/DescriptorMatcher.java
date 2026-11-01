package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface DescriptorMatcher {
    boolean matchesDescriptor(String string) throws LiraException, IOException;
}
