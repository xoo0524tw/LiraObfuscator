package net.allenpixel.obfuscator.core.classfile.insn;

import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPoolEntry;

public interface ConstantPoolOperand {
    ConstantPoolEntry getConstantPoolEntry();
}
