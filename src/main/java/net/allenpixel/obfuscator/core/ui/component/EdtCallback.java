package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface EdtCallback {
    void handleChangeOnEdt(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException;
}
