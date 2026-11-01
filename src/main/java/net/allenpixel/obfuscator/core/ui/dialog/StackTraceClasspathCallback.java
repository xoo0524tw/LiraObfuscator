package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.classfile.hierarchy.LiraClasspath;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class StackTraceClasspathCallback extends CallbackAdapter {
    public final StackTraceTranslateDialog translateDialog;

    public void onClasspathSelected(LiraClasspath liraClasspath) {
        if (liraClasspath != null) {
            LiraClasspath liraClasspath1 = liraClasspath;
            this.translateDialog.bytecodePathFld.setText(liraClasspath1.getClasspath());
            this.translateDialog.bytecodePathFld.setCaretPosition(0);
        }
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onClasspathSelected((LiraClasspath) object);
    }

    public StackTraceClasspathCallback(StackTraceTranslateDialog stackTraceTranslateDialog) {
        this.translateDialog = stackTraceTranslateDialog;
    }
}
