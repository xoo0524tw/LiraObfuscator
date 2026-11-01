package net.allenpixel.obfuscator.core.classfile.insn;

public interface LocalVariableProvider {
    LocalVariableSlot lookupSlot(int ba, LocalVariableAccessKind localVariableAccessKind, int bb);
}
