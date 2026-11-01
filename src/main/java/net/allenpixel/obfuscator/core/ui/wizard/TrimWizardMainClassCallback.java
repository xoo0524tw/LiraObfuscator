package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class TrimWizardMainClassCallback extends CallbackAdapter {
    public final TrimWizardController controller;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.controller.restoreMainWindow();
    }

    public TrimWizardMainClassCallback(TrimWizardController trimWizardController) {
        this.controller = trimWizardController;
    }

    public void handleExclusionsResult(Integer integer) {
        TrimWizardStepCallback trimWizardStepCallback = new TrimWizardStepCallback(this);
        TrimWizardStepCallback trimWizardStepCallback1 = trimWizardStepCallback;
        this.controller.onTrimExclusionsClosed(integer, trimWizardStepCallback1);
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.handleExclusionsResult((Integer) object);
    }
}
