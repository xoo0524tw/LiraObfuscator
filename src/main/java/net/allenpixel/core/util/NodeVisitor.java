package net.allenpixel.core.util;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface NodeVisitor {
    void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException;
}
