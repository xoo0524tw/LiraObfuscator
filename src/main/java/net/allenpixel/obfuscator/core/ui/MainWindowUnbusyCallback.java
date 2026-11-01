package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class MainWindowUnbusyCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;

    public MainWindowUnbusyCallback(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    public void clearBusyState() {
        this.mainWindow.setBusy(false);
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.clearBusyState();
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.setBusy(false);
    }
}
