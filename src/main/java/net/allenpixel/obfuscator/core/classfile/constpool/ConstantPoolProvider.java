package net.allenpixel.obfuscator.core.classfile.constpool;

public interface ConstantPoolProvider {
    ConstantPoolEntry getConstantPoolEntry(int ba);
}
