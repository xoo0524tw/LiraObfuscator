package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class IdentityValueHolder extends ObservableHolder {
    public IdentityValueHolder() throws LiraException, IOException {
        super(null);
    }

    @Override
    public int hashCode() {
        return this.value != null ? System.identityHashCode(this.value) : 0;
    }

    @Override
    public boolean equals(Object object) {
        if (!(object instanceof IdentityValueHolder)) {
            return false;
        } else {
            return this.value != null ? this.value == ((IdentityValueHolder) object).getValue() : object == null;
        }
    }

    public IdentityValueHolder(Object object) throws LiraException, IOException {
        super(object);
    }
}
