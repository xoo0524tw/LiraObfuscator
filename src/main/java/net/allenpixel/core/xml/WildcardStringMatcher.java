package net.allenpixel.core.xml;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.IOException;

public class WildcardStringMatcher implements DescriptorMatcher {
    public static final DescriptorMatcher MATCH_ALL = new WildcardStringMatcher("*");
    public final String pattern;

    public WildcardStringMatcher(String string) {
        this.pattern = string;
    }

    @Override
    public boolean matchesDescriptor(String string) throws FacetException, IOException {
        return FacetStringUtils.matchesWildcard(string, this.pattern);
    }
}
