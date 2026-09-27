package net.allenpixel.core.util;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface ObservableModel {
    void notifyObservers(Object object, Object object1, Object object2) throws FacetException, IOException;

    void notifyObserver(NodeVisitor nodeVisitor) throws FacetException, IOException;

    void setChanged();

    void setChangedAndNotify() throws FacetException, IOException;

    void addObserver(NodeVisitor nodeVisitor);

    void notifyObserverWithoutArgs(NodeVisitor nodeVisitor) throws FacetException, IOException;

    void notifyObservers() throws FacetException, IOException;

    void removeObserver(Object object);
}
