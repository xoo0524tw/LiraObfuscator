package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.NodeVisitor;
import net.allenpixel.obfuscator.core.util.ObservableHolder;
import net.allenpixel.obfuscator.core.util.ObservableModel;
import net.allenpixel.obfuscator.core.util.VisitableNode;

import java.io.IOException;

public class SelectionHolder extends ObservableHolder implements NodeVisitor {
    public void selectNode(VisitableNode visitableNode) throws LiraException, IOException {
        this.setSelectedNode(visitableNode);
    }

    @Override
    public void setValue(Object object) throws LiraException, IOException {
        this.selectNode((VisitableNode) object);
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException {
        this.setChanged();
        this.notifyObservers(object, object1, object2);
    }

    public void setSelectedNode(VisitableNode visitableNode) throws LiraException, IOException {
        if (visitableNode != this.value) {
            if (this.value != null) {
                ((VisitableNode) this.value).removeObserver(this);
            }

            super.setValue(visitableNode);
            if (visitableNode != null) {
                visitableNode.addObserver(this);
            }
        }
    }

    public SelectionHolder() throws LiraException, IOException {
    }

    public VisitableNode getSelectedNode() {
        return (VisitableNode) super.getValue();
    }
}
