package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperContinueCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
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
