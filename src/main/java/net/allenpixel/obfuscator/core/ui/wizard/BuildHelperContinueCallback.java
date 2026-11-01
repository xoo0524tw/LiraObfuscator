package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperContinueCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        if (this.wizard.saveDirectory == null) {
            this.wizard.showDefaultSaveDialog();
        } else {
            this.wizard.showSaveDialog(this.wizard.saveDirectory);
        }
    }

    public BuildHelperContinueCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
