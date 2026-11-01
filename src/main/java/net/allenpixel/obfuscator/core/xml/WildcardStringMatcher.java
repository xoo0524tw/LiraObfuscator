package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;

import java.io.IOException;

public class WildcardStringMatcher implements DescriptorMatcher {
    public static final DescriptorMatcher MATCH_ALL = new WildcardStringMatcher("*");
    public final String pattern;

    public WildcardStringMatcher(String string) {
        this.pattern = string;
    }

    @Override
    public boolean matchesDescriptor(String string) throws LiraException, IOException {
        return LiraStringUtils.matchesWildcard(string, this.pattern);
    }
}
