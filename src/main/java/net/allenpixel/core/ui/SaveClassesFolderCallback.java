package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.DialogCallback;

import java.io.File;
import java.io.IOException;

public class SaveClassesFolderCallback extends CallbackAdapter {
    public final FacetMainWindow mainWindow;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.saveToFolder((File) object);
    }

    public SaveClassesFolderCallback(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }

    public void ignoreResult() {
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.mainWindow.setBusy(false);
    }

    public void saveToFolder(File file1) {
        if (file1 != null) {
            this.mainWindow.saveClasses(file1, (DialogCallback) null);
        }
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.ignoreResult();
    }
}
