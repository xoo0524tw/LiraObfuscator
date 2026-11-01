package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;
import net.allenpixel.obfuscator.core.ui.dialog.CopyableMessageDialog;

import java.io.IOException;

public class BuildHelperOpenCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    public BuildHelperOpenCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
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
                            + "Lira"
                            + " classpath or class file selections."
            );
            BuildHelperWizard.accessShowOpenClassesDialog(this.wizard, this.wizard.inputRoots);
        }
    }
}
