package net.allenpixel.core.ui.component;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.NodeVisitor;
import net.allenpixel.core.util.ObservableHolder;
import net.allenpixel.core.util.ObservableModel;
import net.allenpixel.core.util.VisitableNode;

import java.io.IOException;

public class SelectionHolder extends ObservableHolder implements NodeVisitor {
    public void selectNode(VisitableNode visitableNode) throws FacetException, IOException {
        this.setSelectedNode(visitableNode);
    }

    @Override
    public void setValue(Object object) throws FacetException, IOException {
        this.selectNode((VisitableNode) object);
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException {
        this.setChanged();
        this.notifyObservers(object, object1, object2);
    }

    public void setSelectedNode(VisitableNode visitableNode) throws FacetException, IOException {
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

    public SelectionHolder() throws FacetException, IOException {
    }

    public VisitableNode getSelectedNode() {
        return (VisitableNode) super.getValue();
    }
}
