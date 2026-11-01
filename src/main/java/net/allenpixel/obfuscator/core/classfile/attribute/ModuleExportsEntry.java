package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.AccessFlags;
import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.ClassFileInputStream;
import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPoolEntry;
import net.allenpixel.obfuscator.core.classfile.constpool.ResolvedConstantModule;
import net.allenpixel.obfuscator.core.classfile.constpool.ResolvedPackageConstant;
import net.allenpixel.obfuscator.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.obfuscator.core.exceptions.ClassFileFormatException;
import net.allenpixel.obfuscator.core.util.LiraAssert;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.DataOutputStream;
import java.io.IOException;

public class ModuleExportsEntry extends ClassFileComponent {
    public ResolvedPackageConstant exportedPackage;
    public final AccessFlags exportsFlags;
    public final ResolvedConstantModule[] exportsTo;

    @Override
    public void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc) {
        usedConstantsCollector.markUsed(this.exportedPackage, this, this.getParent());

        for (ResolvedConstantModule resolvedConstantModule : this.exportsTo) {
            usedConstantsCollector.markUsed(resolvedConstantModule, this, this.getParent());
        }
    }

    public void writeRemapped(DataOutputStream dataOutputStream) throws IOException {
        this.writeTo(dataOutputStream);
    }

    public ModuleExportsEntry(ClassFileComponent classFileComponent, ClassFileInputStream classFileInputStream) throws ClassFileFormatException, IOException {
        super(classFileComponent);
        int ba = classFileInputStream.readUnsignedShort();
        ConstantPoolEntry constantPoolEntry = classFileComponent.getConstantPoolEntry(ba);
        if (constantPoolEntry == null) {
            throw new ClassFileFormatException(
                    classFileComponent.getOwningClass().getLocationName() + " : Illegal constant pool index in attribute : " + ba + " : File is probably corrupt (P)"
            );
        }

        if (!(constantPoolEntry instanceof ResolvedPackageConstant)) {
            throw new ClassFileFormatException(
                    classFileComponent.getOwningClass().getLocationName()
                            + " : Invalid attribute : "
                            + ba
                            + " : '"
                            + constantPoolEntry.getClass().getName()
                            + "' : File is probably corrupt (Q)"
            );
        }

        this.exportedPackage = (ResolvedPackageConstant) constantPoolEntry;
        this.exportsFlags = new AccessFlags(this, classFileInputStream);
        int bb = classFileInputStream.readUnsignedShort();
        this.exportsTo = new ResolvedConstantModule[bb];

        for (int i = 0; i < bb; i++) {
            int bd = classFileInputStream.readUnsignedShort();
            constantPoolEntry = classFileComponent.getConstantPoolEntry(bd);
            if (constantPoolEntry == null) {
                throw new ClassFileFormatException(
                        classFileComponent.getOwningClass().getLocationName()
                                + " : Illegal constant pool index in attribute : "
                                + bd
                                + " : File is probably corrupt (R)"
                );
            }

            if (!(constantPoolEntry instanceof ResolvedConstantModule)) {
                throw new ClassFileFormatException(
                        classFileComponent.getOwningClass().getLocationName()
                                + " : Invalid attribute : "
                                + bd
                                + " : '"
                                + constantPoolEntry.getClass().getName()
                                + "' : File is probably corrupt (S)"
                );
            }

            this.exportsTo[i] = (ResolvedConstantModule) constantPoolEntry;
        }

        if (!LiraUtils.allUnique(this.exportsTo)) {
            StringBuilder stringBuilder = new StringBuilder();
            stringBuilder.append("Invalid 'Module' attribute in class '");
            stringBuilder.append(this.getLocationName());
            stringBuilder.append("' : Duplicate 'export to' module names : ");
            int be = 0;
            int bf = 0;

            for (ResolvedConstantModule[] resolvedConstantModules = this.exportsTo; bf < resolvedConstantModules.length; resolvedConstantModules = this.exportsTo) {
                stringBuilder.append(this.exportsTo[be].getValueString());
                if (be < this.exportsTo.length - 1) {
                    stringBuilder.append(", ");
                }

                bf = ++be;
            }

            LiraAssert.assertTrue(false, new String[]{stringBuilder.toString()});
        }
    }

    public void writeTo(DataOutputStream dataOutputStream) throws IOException {
        dataOutputStream.writeShort(this.exportedPackage.getIndex());
        dataOutputStream.writeShort(this.exportsFlags.getFlags());
        dataOutputStream.writeShort(this.exportsTo.length);

        for (ResolvedConstantModule resolvedConstantModule : this.exportsTo) {
            dataOutputStream.writeShort(resolvedConstantModule.getIndex());
        }
    }
}
