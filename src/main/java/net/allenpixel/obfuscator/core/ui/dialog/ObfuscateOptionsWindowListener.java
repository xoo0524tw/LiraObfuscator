package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.util.LiraUtils;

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
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public ObfuscateOptionsWindowListener(ObfuscateOptionsDialogBase obfuscateOptionsDialogBase) {
        this.obfuscateOptionsDialog = obfuscateOptionsDialogBase;
    }
}
