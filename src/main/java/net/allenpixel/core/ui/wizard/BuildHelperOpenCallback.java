package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.OperationStatusCallback;
import net.allenpixel.core.ui.dialog.CopyableMessageDialog;

import java.io.IOException;

public class BuildHelperOpenCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    public BuildHelperOpenCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        if (this.isSuccessful()) {
            BuildHelperWizard.accessShowOpeningInfo(this.wizard);
        } else {
            String string = this.getStatusMessage() != null ? " : " + this.getStatusMessage() + "." : "";
            new CopyableMessageDialog(
                    this.wizard.mainWindow,
                    "Serious Error",
                    "Class not found.",
                    "Error while opening classes."
                            + string
                            + " Cannot proceed to next step. Please adjust your "
                            + "Facet"
                            + " classpath or class file selections."
            );
            BuildHelperWizard.accessShowOpenClassesDialog(this.wizard, this.wizard.inputRoots);
        }
    }
}
