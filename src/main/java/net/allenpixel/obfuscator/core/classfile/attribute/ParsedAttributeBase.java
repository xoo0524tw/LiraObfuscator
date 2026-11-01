package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.ClassFileInputStream;
import net.allenpixel.obfuscator.core.classfile.constpool.ConstantUtf8;
import net.allenpixel.obfuscator.core.util.ListMultimap;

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
