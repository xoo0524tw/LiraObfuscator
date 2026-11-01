package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.io.File;
import java.io.IOException;

public class SaveClassesFolderCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.saveToFolder((File) object);
    }

    public SaveClassesFolderCallback(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    public void ignoreResult() {
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.setBusy(false);
    }

    public void saveToFolder(File file1) {
        if (file1 != null) {
            this.mainWindow.saveClasses(file1, (DialogCallback) null);
        }
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.ignoreResult();
    }
}
