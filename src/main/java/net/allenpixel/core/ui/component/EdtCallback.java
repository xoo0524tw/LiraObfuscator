package net.allenpixel.core.ui.component;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface EdtCallback {
    void handleChangeOnEdt(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException;
}
