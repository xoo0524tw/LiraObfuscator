package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.ClassFileInputStream;
import net.allenpixel.core.classfile.constpool.ConstantUtf8;
import net.allenpixel.core.util.ListMultimap;

import java.io.IOException;

public abstract class ParsedAttributeBase extends Attribute {
    public byte[] rawBytes;
    public boolean valid = true;

    public ParsedAttributeBase(ClassFileComponent classFileComponent, ConstantUtf8 constantUtf8) {
        super(classFileComponent, constantUtf8, 2);
    }

    public final boolean isValid() {
        return this.valid;
    }

    public ParsedAttributeBase(
            ClassFileComponent classFileComponent, int ba, String string, ClassFileInputStream classFileInputStream, ListMultimap listMultimap
    ) throws IOException {
        super(classFileComponent, ba, string, classFileInputStream, listMultimap);
    }
}
