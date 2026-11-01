package net.allenpixel.obfuscator.core.obfuscator.parameters;

import net.allenpixel.obfuscator.core.classfile.insn.LocalVariableSlot;

public abstract class KeyParameterValue {
    public final LocalVariableSlot localVariableSlot;

    public KeyParameterValue(LocalVariableSlot localVariableSlot1) {
        this.localVariableSlot = localVariableSlot1;
    }

    public int getSlotIndex() {
        return this.localVariableSlot.getIndex();
    }

    public abstract boolean isLongKey();
}
