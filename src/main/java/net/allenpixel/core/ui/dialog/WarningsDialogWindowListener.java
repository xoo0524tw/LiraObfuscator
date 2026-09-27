package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.ui.component.SwingUtils;
import net.allenpixel.core.util.FacetUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class WarningsDialogWindowListener extends WindowAdapter {
    public final ClassOpenWarningsDialog warningsDialog;

    @Override
    public void windowClosed(WindowEvent windowEvent) {
    }

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.warningsDialog.closeDialog();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public WarningsDialogWindowListener(ClassOpenWarningsDialog classOpenWarningsDialog) {
        this.warningsDialog = classOpenWarningsDialog;
    }

    @Override
    public void windowActivated(WindowEvent windowEvent) {
        SwingUtils.requestFocusOnEdt(this.warningsDialog.okBtn);
    }
}
