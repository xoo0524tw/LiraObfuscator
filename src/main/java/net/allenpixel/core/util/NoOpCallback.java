package net.allenpixel.core.util;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.DefaultNoOpCallback;

import java.io.IOException;

public class NoOpCallback implements DialogCallback {
    public static NoOpCallback instance = new DefaultNoOpCallback();

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1) {
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws FacetException, IOException {
    }

    public static NoOpCallback getInstance() {
        return instance;
    }
}
