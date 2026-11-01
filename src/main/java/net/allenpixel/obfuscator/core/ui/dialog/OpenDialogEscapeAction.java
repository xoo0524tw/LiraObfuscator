package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;

public class OpenDialogEscapeAction extends AbstractAction {
    public final OpenClassesDialog openClassesDialog;

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            if (this.openClassesDialog.isEnabled()) {
                this.openClassesDialog.cancelOpen();
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public OpenDialogEscapeAction(OpenClassesDialog openClassesDialog1) {
        this.openClassesDialog = openClassesDialog1;
    }
}
