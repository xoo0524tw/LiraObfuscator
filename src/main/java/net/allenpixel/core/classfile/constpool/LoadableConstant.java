package net.allenpixel.core.classfile.constpool;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface LoadableConstant extends ConstantReferenceVisitable {
    void setValueFromString(String string) throws FacetException, IOException;

    @Override
    boolean registerUsage(UsedConstantsCollector usedConstantsCollector, Object object, Object object1);

    String getEditableValue();

    String getTypeName();
}
