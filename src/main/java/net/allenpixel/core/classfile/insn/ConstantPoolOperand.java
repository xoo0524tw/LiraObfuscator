package net.allenpixel.core.classfile.insn;

import net.allenpixel.core.classfile.constpool.ConstantPoolEntry;

public interface ConstantPoolOperand {
    ConstantPoolEntry getConstantPoolEntry();
}
