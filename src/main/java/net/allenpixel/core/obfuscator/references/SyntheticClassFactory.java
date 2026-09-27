package net.allenpixel.core.obfuscator.references;

import net.allenpixel.core.classfile.ProgramClass;
import net.allenpixel.core.exceptions.FacetException;

public interface SyntheticClassFactory {
    ProgramClass createSyntheticClass(String string, int ba, int bb, int bc, Object object) throws FacetException;
}
