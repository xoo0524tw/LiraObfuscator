package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.ClassFileInputStream;
import net.allenpixel.core.classfile.insn.InstructionUsageFlag;
import net.allenpixel.core.classfile.insn.LabelInstruction;
import net.allenpixel.core.classfile.insn.LabelTargetHolder;
import net.allenpixel.core.classfile.insn.TypeInstruction;
import net.allenpixel.core.util.ListMultimap;
import net.allenpixel.core.util.SetMultiMap;
import net.allenpixel.core.util.FacetAssert;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

public class UninitializedVerificationType extends VerificationTypeInfo implements LabelTargetHolder {
    public LabelInstruction offsetLabel;
    public TypeInstruction newInstruction;
    private static final String INVALID_ENTRY_MESSAGE = "Invalid StackMap Entry in ";

    @Override
    public void bindLabel(Integer integer, LabelInstruction labelInstruction) {
        this.offsetLabel = labelInstruction;
    }

    @Override
    public InstructionUsageFlag getUsageFlag() {
        return InstructionUsageFlag.SET_USAGE_STACK_MAP;
    }

    public UninitializedVerificationType(ClassFileComponent classFileComponent, int ba, ClassFileInputStream classFileInputStream, ListMultimap listMultimap) throws IOException {
        super(classFileComponent, ba);
        int bb = classFileInputStream.readUnsignedShort();
        listMultimap.addValue(integerCache.valueOf(bb), this);
    }

    @Override
    public boolean isSameType(VerificationTypeInfo verificationTypeInfo) {
        if (this.tag == verificationTypeInfo.tag) {
            UninitializedVerificationType uninitializedVerificationType1 = (UninitializedVerificationType) verificationTypeInfo;
            return this.newInstruction == uninitializedVerificationType1.newInstruction;
        } else {
            return false;
        }
    }

    @Override
    public void writeRemapped(DataOutputStream dataOutputStream, Map map1) throws IOException {
        if (!this.valid) {
            FacetAssert.assertTrue(false, new String[]{INVALID_ENTRY_MESSAGE + this.getDottedClassName()});
        }

        dataOutputStream.writeByte(this.tag);
        if (this.offsetLabel != null) {
            dataOutputStream.writeShort(this.offsetLabel.getOffset());
        } else {
            dataOutputStream.writeShort(this.newInstruction.getBytecodeOffset());
        }
    }

    public UninitializedVerificationType(ClassFileComponent classFileComponent, TypeInstruction typeInstruction) {
        super(classFileComponent, 8);
        this.newInstruction = typeInstruction;
    }

    @Override
    public void registerLabelTargets(SetMultiMap setMultiMap) {
        if (this.offsetLabel != null) {
            setMultiMap.addValue(this.offsetLabel, this);
        }
    }
}
