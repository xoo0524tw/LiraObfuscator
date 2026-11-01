package net.allenpixel.obfuscator.core.obfuscator.parameters;

import net.allenpixel.obfuscator.core.classfile.insn.LocalVariableSlot;

public class LongKeyParameterValue extends KeyParameterValue {
    private final long keyValue;

    public long getKeyValue() {
        return this.keyValue;
    }

    @Override
    public boolean isLongKey() {
        return true;
    }

    public LongKeyParameterValue(LocalVariableSlot localVariableSlot1, long keyValue) {
        super(localVariableSlot1);
        this.keyValue = keyValue;
    }
}
