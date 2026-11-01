package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.io.IOException;

public class MainWindowCompletionCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;
    public final DialogCallback dialogCallback;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.restoreDefaultCursor();
        if (this.dialogCallback == null) {
            this.mainWindow.setBusy(false);
        }
    }

    public MainWindowCompletionCallback(LiraMainWindow liraMainWindow, DialogCallback dialogCallback1) {
        this.mainWindow = liraMainWindow;
        this.dialogCallback = dialogCallback1;
    }
}
