package net.allenpixel.obfuscator.core.util;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface DialogCallback {
    void onDialogCancelled() throws LiraException, IOException;

    void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5) throws LiraException, IOException;

    void onDialogResult(Object object) throws LiraException, IOException;

    void onDialogResult_v(Object object, Object object1) throws LiraException, IOException;

    void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object4, Object object5, Object object6, Object object7) throws LiraException, IOException;

    void onDialogResult(Object object, Object object1);
}
