package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class TrimOptionsWindowCloser extends WindowAdapter {
    public final DeleteAttributesDialog deleteAttributesDialog;

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.deleteAttributesDialog.closeFrame();
            this.deleteAttributesDialog.dialogCallback.onDialogCancelled();
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public TrimOptionsWindowCloser(DeleteAttributesDialog deleteAttributesDialog1) {
        this.deleteAttributesDialog = deleteAttributesDialog1;
    }
}
