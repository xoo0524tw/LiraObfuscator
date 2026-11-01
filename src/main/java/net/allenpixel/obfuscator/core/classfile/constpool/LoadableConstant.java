package net.allenpixel.obfuscator.core.classfile.constpool;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface LoadableConstant extends ConstantReferenceVisitable {
    void setValueFromString(String string) throws LiraException, IOException;

    @Override
    boolean registerUsage(UsedConstantsCollector usedConstantsCollector, Object object, Object object1);

    String getEditableValue();

    String getTypeName();
}
