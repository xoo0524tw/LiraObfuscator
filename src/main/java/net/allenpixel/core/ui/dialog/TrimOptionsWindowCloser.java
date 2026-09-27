package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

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
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public TrimOptionsWindowCloser(DeleteAttributesDialog deleteAttributesDialog1) {
        this.deleteAttributesDialog = deleteAttributesDialog1;
    }
}
