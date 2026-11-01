package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.obfuscator.core.classfile.insn.InstructionUsageFlag;
import net.allenpixel.obfuscator.core.classfile.insn.LabelInstruction;
import net.allenpixel.obfuscator.core.classfile.insn.LabelTargetHolder;
import net.allenpixel.obfuscator.core.util.SetMultiMap;

public abstract class StackMapFrame extends ClassFileComponent implements LabelTargetHolder {
    public int offset;
    public LabelInstruction label;
    public boolean valid = true;

    public LabelInstruction getLabel() {
        return this.label;
    }

    @Override
    public abstract void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc);

    @Override
    public void registerLabelTargets(SetMultiMap setMultiMap) {
        setMultiMap.addValue(this.label, this);
    }

    public abstract int getFrameSize();

    @Override
    public final void bindLabel(Integer integer, LabelInstruction labelInstruction) {
        this.label = labelInstruction;
    }

    public StackMapFrame(ClassFileComponent classFileComponent) {
        super(classFileComponent);
    }

    public final boolean isValid() {
        return this.valid;
    }

    @Override
    public InstructionUsageFlag getUsageFlag() {
        return InstructionUsageFlag.SET_USAGE_STACK_MAP;
    }
}
