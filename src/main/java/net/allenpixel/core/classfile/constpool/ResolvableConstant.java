package net.allenpixel.core.classfile.constpool;

import net.allenpixel.core.exceptions.ClassFileFormatException;
import net.allenpixel.core.util.ListMultimap;

public interface ResolvableConstant {
    int getIndex();

    ConstantPoolEntry resolve(ListMultimap listMultimap, ListMultimap listMultimap1, ListMultimap listMultimap2, ListMultimap listMultimap3) throws ClassFileFormatException;
}
