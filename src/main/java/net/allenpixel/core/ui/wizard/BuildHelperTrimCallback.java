package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperTrimCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        if (this.isSuccessful()) {
            BuildHelperWizard.accessShowNameExclusionsDialog(this.wizard);
        } else {
            BuildHelperWizard.accessShowTrimOptionsDialog(this.wizard, this.wizard.trimOptions);
        }
    }

    public BuildHelperTrimCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
