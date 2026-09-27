package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class OpenClassesDoneCallback extends CallbackAdapter {
    public final FacetMainWindow mainWindow;
    public final OperationStatusCallback statusCallback;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.mainWindow.restoreDefaultCursor();
        FacetMainWindow.getStatusHolder(this.mainWindow).setValue(" ");
        if (this.statusCallback == null) {
            this.mainWindow.setBusy(false);
        }
    }

    public OpenClassesDoneCallback(FacetMainWindow facetMainWindow, OperationStatusCallback operationStatusCallback) {
        this.mainWindow = facetMainWindow;
        this.statusCallback = operationStatusCallback;
    }
}
