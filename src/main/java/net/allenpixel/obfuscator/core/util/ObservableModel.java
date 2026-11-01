package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface ObservableModel {
    void notifyObservers(Object object, Object object1, Object object2) throws LiraException, IOException;

    void notifyObserver(NodeVisitor nodeVisitor) throws LiraException, IOException;

    void setChanged();

    void setChangedAndNotify() throws LiraException, IOException;

    void addObserver(NodeVisitor nodeVisitor);

    void notifyObserverWithoutArgs(NodeVisitor nodeVisitor) throws LiraException, IOException;

    void notifyObservers() throws LiraException, IOException;

    void removeObserver(Object object);
}
