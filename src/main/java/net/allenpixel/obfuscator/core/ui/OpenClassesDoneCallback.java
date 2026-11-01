package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class OpenClassesDoneCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;
    public final OperationStatusCallback statusCallback;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.restoreDefaultCursor();
        LiraMainWindow.getStatusHolder(this.mainWindow).setValue(" ");
        if (this.statusCallback == null) {
            this.mainWindow.setBusy(false);
        }
    }

    public OpenClassesDoneCallback(LiraMainWindow liraMainWindow, OperationStatusCallback operationStatusCallback) {
        this.mainWindow = liraMainWindow;
        this.statusCallback = operationStatusCallback;
    }
}
