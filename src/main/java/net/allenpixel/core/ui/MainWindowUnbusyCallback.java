package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class MainWindowUnbusyCallback extends CallbackAdapter {
    public final FacetMainWindow mainWindow;

    public MainWindowUnbusyCallback(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }

    public void clearBusyState() {
        this.mainWindow.setBusy(false);
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.clearBusyState();
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.mainWindow.setBusy(false);
    }
}
