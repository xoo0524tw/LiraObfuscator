package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.ClassFileInputStream;
import net.allenpixel.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.core.classfile.insn.LabelInstruction;
import net.allenpixel.core.util.IntegerCache;
import net.allenpixel.core.util.ListMultimap;
import net.allenpixel.core.util.MutableInt;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

public class SameFrameExtended extends StackMapTableFrame {
    public final int offsetDelta;

    @Override
    public int getFrameType() {
        return 251;
    }

    @Override
    public int getFrameSize() {
        byte ba = 1;
        return ba + 2;
    }

    public SameFrameExtended(ClassFileComponent classFileComponent, ClassFileInputStream classFileInputStream, ListMultimap listMultimap, MutableInt mutableInt) throws IOException {
        super(classFileComponent);
        IntegerCache integerCache1 = IntegerCache.getInstance();
        this.offsetDelta = classFileInputStream.readUnsignedShort();
        int value = mutableInt.getValue();
        if (value == -1) {
            this.offset = this.offsetDelta;
        } else {
            this.offset = value + 1 + this.offsetDelta;
        }

        mutableInt.setValue(this.offset);
        listMultimap.addValue(integerCache1.valueOf(this.offset), this);
    }

    @Override
    public void writeRemapped(DataOutputStream dataOutputStream, Map map1) throws IOException {
        dataOutputStream.writeByte(this.getFrameType());
        dataOutputStream.writeShort(this.offsetDelta);
    }

    @Override
    public final void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc) {
    }

    public SameFrameExtended(StackMapTableAttribute stackMapTableAttribute, LabelInstruction labelInstruction, int offsetDelta) {
        super(stackMapTableAttribute);
        this.label = labelInstruction;
        this.offsetDelta = offsetDelta;
        this.valid = true;
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void staticInit() {
    }
}
