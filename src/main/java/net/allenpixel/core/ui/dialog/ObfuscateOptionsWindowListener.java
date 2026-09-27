package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class ObfuscateOptionsWindowListener extends WindowAdapter {
    public final ObfuscateOptionsDialogBase obfuscateOptionsDialog;

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.obfuscateOptionsDialog.closeFrame();
            this.obfuscateOptionsDialog.callback.onDialogCancelled();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public ObfuscateOptionsWindowListener(ObfuscateOptionsDialogBase obfuscateOptionsDialogBase) {
        this.obfuscateOptionsDialog = obfuscateOptionsDialogBase;
    }
}
