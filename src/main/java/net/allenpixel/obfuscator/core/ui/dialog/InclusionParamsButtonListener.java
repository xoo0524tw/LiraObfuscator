package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

public class InclusionParamsButtonListener implements ActionListener {
    public final InclusionParametersDialog inclusionParametersDialog;

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            Object object = actionEvent.getSource();
            if (object == InclusionParametersDialog.accessPreviousButton(this.inclusionParametersDialog)) {
                this.inclusionParametersDialog.goPrevious();
            } else if (object == this.inclusionParametersDialog.okBtn) {
                this.inclusionParametersDialog.acceptParameters();
            } else if (object == this.inclusionParametersDialog.cancelBtn) {
                this.inclusionParametersDialog.cancelDialog();
            } else if (object == this.inclusionParametersDialog.helpBtn) {
                this.inclusionParametersDialog.showHelp();
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public InclusionParamsButtonListener(InclusionParametersDialog inclusionParametersDialog1) {
        this.inclusionParametersDialog = inclusionParametersDialog1;
    }
}
