package net.allenpixel.obfuscator.core.classfile.hierarchy;

import net.allenpixel.obfuscator.core.classfile.AbstractFieldInfo;
import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.ClassFileInputStream;
import net.allenpixel.obfuscator.core.classfile.FieldSignature;
import net.allenpixel.obfuscator.core.classfile.attribute.Attribute;
import net.allenpixel.obfuscator.core.classfile.attribute.IgnoredAttribute;
import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPoolEntry;
import net.allenpixel.obfuscator.core.classfile.constpool.ConstantUtf8;
import net.allenpixel.obfuscator.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.obfuscator.core.exceptions.ClassFileFormatException;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ListMultimap;

import java.io.IOException;
import java.util.Map;

public class LibraryFieldInfo extends AbstractFieldInfo {
    @Override
    public boolean isProgramMember() {
        return false;
    }

    @Override
    public void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc) {
    }

    public void applyFieldRename(Map map1) throws LiraException, IOException {
        FieldSignature fieldSignature = this.getSignature();
        FieldSignature fieldSignature1 = (FieldSignature) map1.get(fieldSignature);
        if (fieldSignature1 != null && !fieldSignature1.equals(fieldSignature)) {
            this.setName(fieldSignature1.getName());
        }
    }

    public LibraryFieldInfo(ClassFileComponent classFileComponent, ClassFileInputStream classFileInputStream, ListMultimap listMultimap) throws ClassFileFormatException, IOException {
        super(classFileComponent, classFileInputStream, listMultimap);
        this.attributes = new Attribute[this.attributeCount];

        for (int i = 0; i < this.attributeCount; i++) {
            int bb = classFileInputStream.readUnsignedShort();
            ConstantPoolEntry constantPoolEntry = classFileComponent.getConstantPoolEntry(bb);
            if (constantPoolEntry == null) {
                throw new ClassFileFormatException(
                        classFileComponent.getOwningClass().getLocationName()
                                + " : Illegal constant pool index in attribute : "
                                + bb
                                + " : File is probably corrupt (H)"
                );
            }

            if (!(constantPoolEntry instanceof ConstantUtf8)) {
                throw new ClassFileFormatException(
                        classFileComponent.getOwningClass().getLocationName()
                                + " : Invalid attribute : "
                                + bb
                                + " : '"
                                + constantPoolEntry.getClass().getName()
                                + "' : File is probably corrupt (I)"
                );
            }

            String string = ((ConstantUtf8) constantPoolEntry).getValue();
            this.attributes[i] = new IgnoredAttribute(classFileComponent, bb, string, classFileInputStream, listMultimap);
        }
    }

    public LibraryFieldInfo(ClassFileBase classFileBase, ConstantUtf8 constantUtf8, ConstantUtf8 constantUtf81, Attribute[] attributes1) {
        super(classFileBase, constantUtf8, constantUtf81, attributes1, 2);

        for (int i = 0; i < attributes1.length; i++) {
            attributes1[i].setParent(this);
        }
    }
}
