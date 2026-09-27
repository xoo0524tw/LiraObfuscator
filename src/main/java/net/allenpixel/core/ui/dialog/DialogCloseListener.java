package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class DialogCloseListener extends WindowAdapter {
    public final EscapeClosingDialogBase dialog;

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.dialog.closeDialog();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public DialogCloseListener(EscapeClosingDialogBase escapeClosingDialogBase) {
        this.dialog = escapeClosingDialogBase;
    }
}
