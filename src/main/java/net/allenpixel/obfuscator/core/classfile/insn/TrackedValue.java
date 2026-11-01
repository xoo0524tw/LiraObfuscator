package net.allenpixel.obfuscator.core.classfile.insn;

public interface TrackedValue {
    String getDisplayText();

    boolean isPending();

    boolean isKnown();

    String getStringValue();

    String getCombinedValueKey();

    int getPendingInstructionIndex();

    boolean isConstant();

    String getNormalizedName();
}
