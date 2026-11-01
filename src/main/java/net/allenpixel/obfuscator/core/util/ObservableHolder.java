package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ObservableHolder extends ChangeObservable {
    public Object value;

    public ObservableHolder(Object object) throws LiraException, IOException {
        this.setValue(object);
    }

    public Object getValue() {
        return this.value;
    }

    public boolean isValueNull() {
        return this.value == null;
    }

    public void setValue(Object object) throws LiraException, IOException {
        this.value = object;
        this.setChanged();
        this.notifyObservers(object, null, null);
    }

    public ObservableHolder() throws LiraException, IOException {
        this.setValue(null);
    }

    public ObservableHolder clearValue() throws LiraException, IOException {
        this.setValue(null);
        return this;
    }
}
