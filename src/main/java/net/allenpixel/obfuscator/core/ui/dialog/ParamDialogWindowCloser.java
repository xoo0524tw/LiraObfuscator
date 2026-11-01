package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class ParamDialogWindowCloser extends WindowAdapter {
    public final ParameterListDialog parameterListDialog;

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.parameterListDialog.closeFrame();
            this.parameterListDialog.callback.onDialogCancelled();
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public ParamDialogWindowCloser(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }
}
