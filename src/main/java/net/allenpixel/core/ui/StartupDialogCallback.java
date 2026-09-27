package net.allenpixel.core.ui;

import net.allenpixel.core.Engine;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.NoOpCallback;

import java.awt.Frame;
import java.io.IOException;

public class StartupDialogCallback extends NoOpCallback {
    public final Engine application;

    public StartupDialogCallback(Engine klassMaster) {
        this.application = klassMaster;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        System.exit(0);
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.startMainWindow((Frame) object);
    }

    public void startMainWindow(Frame frame1) throws FacetException, IOException {
        this.application.showMainWindow((FacetMainWindow) frame1);
    }
}
