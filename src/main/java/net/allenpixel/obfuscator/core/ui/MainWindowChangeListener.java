package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ObservableModel;

import java.io.IOException;

public interface MainWindowChangeListener {
    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException;
}
