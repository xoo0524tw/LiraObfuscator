package net.allenpixel.obfuscator.core.classfile.insn;

import net.allenpixel.obfuscator.core.util.SetMultiMap;

public interface LabelTargetHolder {
    InstructionUsageFlag getUsageFlag();

    void bindLabel(Integer integer, LabelInstruction labelInstruction);

    void registerLabelTargets(SetMultiMap setMultiMap);

    String getHolderTypeName(Object object, Object object1, Object object2);
}
