package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.io.IOException;

public class OperationStatusCallback implements DialogCallback {
    public String statusMessage;
    public boolean successful = true;

    public boolean isSuccessful() {
        return this.successful;
    }

    public void setStatus(String string) {
        this.successful = false;
        this.statusMessage = string;
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1) {
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
    }

    public String getStatusMessage() {
        return this.statusMessage;
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws LiraException, IOException {
    }
}
