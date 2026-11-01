package net.allenpixel.obfuscator.core.classfile;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ObservableModel;

import java.io.IOException;

public interface MethodChangeListener extends ConstantPoolSource {
    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException;
}
