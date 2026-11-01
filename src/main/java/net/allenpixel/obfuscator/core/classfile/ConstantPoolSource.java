package net.allenpixel.obfuscator.core.classfile;

import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPoolEntry;

public interface ConstantPoolSource {
    ConstantPoolEntry getConstantPoolEntry(int ba);
}
