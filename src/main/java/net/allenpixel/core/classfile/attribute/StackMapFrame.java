package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.core.classfile.insn.InstructionUsageFlag;
import net.allenpixel.core.classfile.insn.LabelInstruction;
import net.allenpixel.core.classfile.insn.LabelTargetHolder;
import net.allenpixel.core.util.SetMultiMap;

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
