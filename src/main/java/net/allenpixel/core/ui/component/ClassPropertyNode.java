package net.allenpixel.core.ui.component;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.ChangeObservable;
import net.allenpixel.core.util.NodeVisitor;
import net.allenpixel.core.util.ObservableModel;

import java.io.IOException;

public class ClassPropertyNode extends ChangeObservable implements NodeVisitor, EdtCallback {
    public String propertyName;
    public ClassFileComponent ownerComponent;

    public ClassFileComponent getOwnerComponent() {
        return this.ownerComponent;
    }

    public String getPropertyName() {
        return this.propertyName;
    }

    @Override
    public void handleChangeOnEdt(Object object3, Object object, Object object1, Object object2) throws FacetException, IOException {
        this.setChanged();
        this.notifyObservers(object, object1, object2);
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException {
        new EdtCallbackInvoker(this, observableModel1, object, object1, object2);
    }

    public ClassPropertyNode(String string, ClassFileComponent classFileComponent) {
        this.propertyName = string;
        this.ownerComponent = classFileComponent;
    }
}
