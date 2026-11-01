package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.Engine;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.NoOpCallback;

import java.awt.Frame;
import java.io.IOException;

public class StartupDialogCallback extends NoOpCallback {
    public final Engine application;

    public StartupDialogCallback(Engine engine) {
        this.application = engine;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        System.exit(0);
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.startMainWindow((Frame) object);
    }

    public void startMainWindow(Frame frame1) throws LiraException, IOException {
        this.application.showMainWindow((LiraMainWindow) frame1);
    }
}
