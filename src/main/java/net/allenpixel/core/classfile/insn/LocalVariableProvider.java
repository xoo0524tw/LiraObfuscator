package net.allenpixel.core.classfile.insn;

public interface LocalVariableProvider {
    LocalVariableSlot lookupSlot(int ba, LocalVariableAccessKind localVariableAccessKind, int bb);
}
