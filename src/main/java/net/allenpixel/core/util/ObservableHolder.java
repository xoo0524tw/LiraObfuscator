package net.allenpixel.core.util;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ObservableHolder extends ChangeObservable {
    public Object value;

    public ObservableHolder(Object object) throws FacetException, IOException {
        this.setValue(object);
    }

    public Object getValue() {
        return this.value;
    }

    public boolean isValueNull() {
        return this.value == null;
    }

    public void setValue(Object object) throws FacetException, IOException {
        this.value = object;
        this.setChanged();
        this.notifyObservers(object, null, null);
    }

    public ObservableHolder() throws FacetException, IOException {
        this.setValue(null);
    }

    public ObservableHolder clearValue() throws FacetException, IOException {
        this.setValue(null);
        return this;
    }
}
