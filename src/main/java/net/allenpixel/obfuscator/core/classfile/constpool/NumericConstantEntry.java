package net.allenpixel.obfuscator.core.classfile.constpool;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.NodeVisitor;
import net.allenpixel.obfuscator.core.util.ObservableModel;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public abstract class NumericConstantEntry extends ConstantPoolEntry implements LoadableConstant, ObservableModel {
    public List observers;

    @Override
    public void notifyObservers(Object object, Object object1, Object object2) throws LiraException, IOException {
        int ba;
        NodeVisitor[] nodeVisitors;
        synchronized (this) {
            if (this.observers == null) {
                return;
            }

            ba = this.observers.size();
            nodeVisitors = new NodeVisitor[ba];
            nodeVisitors = ((net.allenpixel.obfuscator.core.util.NodeVisitor[]) (this.observers.toArray(nodeVisitors)));
        }

        for (int i = ba - 1; i >= 0; i += -1) {
            if (nodeVisitors[i] != null) {
                nodeVisitors[i].handleObservedChange(this, object, object1, object2);
            }
        }
    }

    @Override
    public final void notifyObserverWithoutArgs(NodeVisitor nodeVisitor) throws LiraException, IOException {
        this.notifyObserver(nodeVisitor);
    }

    @Override
    public final void setChangedAndNotify() throws LiraException, IOException {
        this.setChanged();
        this.notifyObservers();
    }

    @Override
    public synchronized void removeObserver(Object object) {
        if (this.observers != null) {
            this.observers.remove(object);
        }
    }

    @Override
    public void notifyObservers() throws LiraException, IOException {
        this.notifyObservers(null, null, null);
    }

    @Override
    public final void notifyObserver(NodeVisitor nodeVisitor) throws LiraException, IOException {
        nodeVisitor.handleObservedChange(this, null, null, null);
    }

    public NumericConstantEntry(int ba, AbstractConstantPool abstractConstantPool) {
        super(ba, abstractConstantPool);
    }

    @Override
    public final synchronized void addObserver(NodeVisitor nodeVisitor) {
        if (this.observers == null) {
            this.observers = new ArrayList(2);
        }

        if (!this.observers.contains(nodeVisitor)) {
            this.observers.add(nodeVisitor);
        }
    }

    @Override
    public synchronized void setChanged() {
    }
}
