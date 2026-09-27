package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.DialogCallback;

import java.io.IOException;

public class MainWindowCompletionCallback extends CallbackAdapter {
    public final FacetMainWindow mainWindow;
    public final DialogCallback dialogCallback;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.mainWindow.restoreDefaultCursor();
        if (this.dialogCallback == null) {
            this.mainWindow.setBusy(false);
        }
    }

    public MainWindowCompletionCallback(FacetMainWindow facetMainWindow, DialogCallback dialogCallback1) {
        this.mainWindow = facetMainWindow;
        this.dialogCallback = dialogCallback1;
    }
}
