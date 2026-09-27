package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.ObservableModel;

import java.io.IOException;

public interface MainWindowChangeListener {
    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException;
}
