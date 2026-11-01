package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperOpeningCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperOpeningCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    public void onOpeningInfoResult(Integer integer) throws LiraException, IOException {
        BuildHelperWizard.accessOnOpeningInfoResult(this.wizard, integer);
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onOpeningInfoResult((Integer) object);
    }
}
