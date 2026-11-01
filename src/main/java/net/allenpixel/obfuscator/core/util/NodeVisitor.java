package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface NodeVisitor {
    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException;
}
