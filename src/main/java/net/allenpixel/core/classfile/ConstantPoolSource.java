package net.allenpixel.core.classfile;

import net.allenpixel.core.classfile.constpool.ConstantPoolEntry;

public interface ConstantPoolSource {
    ConstantPoolEntry getConstantPoolEntry(int ba);
}
