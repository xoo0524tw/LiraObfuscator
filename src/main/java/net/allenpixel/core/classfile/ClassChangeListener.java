package net.allenpixel.core.classfile;

import net.allenpixel.core.classfile.constpool.ConstantPoolEntry;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.ObservableModel;

import java.io.IOException;

public interface ClassChangeListener {
    ConstantPoolEntry getConstantPoolEntry(int ba);

    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException;
}
