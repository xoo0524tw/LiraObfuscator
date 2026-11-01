


package net.allenpixel.obfuscator.core.util;

import java.util.Set;

public interface NamedSet
        extends Set {
    public String getSetName();

    public Object clone();
}
