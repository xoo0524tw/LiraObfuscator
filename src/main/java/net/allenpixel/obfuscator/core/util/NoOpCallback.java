package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.DefaultNoOpCallback;

import java.io.IOException;

public class NoOpCallback implements DialogCallback {
    public static NoOpCallback instance = new DefaultNoOpCallback();

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1) {
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws LiraException, IOException {
    }

    public static NoOpCallback getInstance() {
        return instance;
    }
}
