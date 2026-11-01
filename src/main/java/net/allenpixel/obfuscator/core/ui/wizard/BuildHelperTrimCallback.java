package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperTrimCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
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
