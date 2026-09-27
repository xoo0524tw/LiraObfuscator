package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.DialogCallback;

import java.io.IOException;

public class OperationStatusCallback implements DialogCallback {
    public String statusMessage;
    public boolean successful = true;

    public boolean isSuccessful() {
        return this.successful;
    }

    public void setStatus(String string) {
        this.successful = false;
        this.statusMessage = string;
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1) {
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
    }

    public String getStatusMessage() {
        return this.statusMessage;
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws FacetException, IOException {
    }
}
