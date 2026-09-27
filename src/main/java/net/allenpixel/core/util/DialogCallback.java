package net.allenpixel.core.util;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface DialogCallback {
    void onDialogCancelled() throws FacetException, IOException;

    void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws FacetException, IOException;

    void onDialogResult(Object object) throws FacetException, IOException;

    void onDialogResult_v(Object object, Object object1) throws FacetException, IOException;

    void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws FacetException, IOException;

    void onDialogResult(Object object, Object object1);
}
