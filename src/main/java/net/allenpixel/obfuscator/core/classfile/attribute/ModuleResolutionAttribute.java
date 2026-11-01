


package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.ClassFileInputStream;
import net.allenpixel.obfuscator.core.classfile.attribute.ParsedAttributeBase;
import net.allenpixel.obfuscator.core.classfile.constpool.ConstantUtf8;
import net.allenpixel.obfuscator.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.obfuscator.core.classfile.constpool.Utf8ConstantReplaceable;
import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;
import net.allenpixel.obfuscator.core.util.ListMultimap;

import java.io.DataOutputStream;
import java.io.IOException;

public class ModuleResolutionAttribute
        extends ParsedAttributeBase
        implements Utf8ConstantReplaceable {
    public int resolutionFlags;

    



    public ModuleResolutionAttribute(ClassFileComponent classFileComponent, int n, String string, ClassFileInputStream classFileInputStream, ListMultimap listMultimap) throws IOException {
        super(classFileComponent, n, string, classFileInputStream, listMultimap);
        this.rawBytes = new byte[this.length];
        classFileInputStream.read(this.rawBytes);
        ClassFileInputStream classFileInputStream2 = ClassFileInputStream.fromBytes(this.rawBytes, false);
        Throwable throwable = null;
        try {
            this.resolutionFlags = classFileInputStream2.readUnsignedShort();
            if (classFileInputStream2 == null) return;
        } catch (Throwable throwable2) {
            try {
                throwable = throwable2;
                throw throwable2;
            } catch (Throwable throwable3) {
                if (classFileInputStream2 == null) throw throwable3;
                if (throwable != null) {
                    try {
                        classFileInputStream2.close();
                        throw throwable3;
                    } catch (Throwable throwable4) {
                        throwable.addSuppressed(throwable4);
                    }
                    throw throwable3;
                } else {
                    classFileInputStream2.close();
                }
                throw throwable3;
            }
        }
        classFileInputStream2.close();
        return;
    }

    @Override
    public void write(DataOutputStream dataOutputStream) throws IOException {
        super.write(dataOutputStream);
        if (this.valid) {
            dataOutputStream.writeShort(this.resolutionFlags);
        } else {
            dataOutputStream.write(this.rawBytes);
        }
    }

    @Override
    public void collectUsedConstants(char c, int n, UsedConstantsCollector usedConstantsCollector, char c2) {
        this.nameConstant.registerUsage(usedConstantsCollector, this, this.getParent());
    }

    @Override
    public void replaceUtf8Constant(ConstantUtf8 constantUtf8, ConstantUtf8 constantUtf82) {
        super.replaceUtf8Constant(constantUtf8, constantUtf82);
    }

    @Override
    public void writeRemapped(DataOutputStream dataOutputStream, Object object, Object object2) throws IOException {
        super.write(dataOutputStream);
        if (this.valid) {
            dataOutputStream.writeShort(this.resolutionFlags);
        } else {
            dataOutputStream.write(this.rawBytes);
        }
    }

    @Override
    public void remapClassNames(Object object, Object object2, Object object3, Object object4) throws LiraProcessingException {
    }
}
