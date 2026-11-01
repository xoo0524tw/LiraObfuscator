package net.allenpixel.obfuscator.core.classfile.constpool;

import net.allenpixel.obfuscator.core.exceptions.ClassFileFormatException;
import net.allenpixel.obfuscator.core.util.ListMultimap;

public interface ResolvableConstant {
    int getIndex();

    ConstantPoolEntry resolve(ListMultimap listMultimap, ListMultimap listMultimap1, ListMultimap listMultimap2, ListMultimap listMultimap3) throws ClassFileFormatException;
}
