package net.allenpixel.obfuscator.core.obfuscator.references;

import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

public interface SyntheticClassFactory {
    ProgramClass createSyntheticClass(String string, int ba, int bb, int bc, Object object) throws LiraException;
}
