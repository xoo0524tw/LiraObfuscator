package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class OptionsDialogCallback extends CallbackAdapter {
    public final ExclusionOptionsController controller;

    public OptionsDialogCallback(ExclusionOptionsController exclusionOptionsController) {
        this.controller = exclusionOptionsController;
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onNameExclusionsResult((Integer) object);
    }

    public void onNameExclusionsResult(Integer integer) {
        OptionsWizardStepCallback optionsWizardStepCallback = new OptionsWizardStepCallback(this);
        OptionsWizardStepCallback optionsWizardStepCallback1 = optionsWizardStepCallback;
        this.controller.onNameExclusionsResult(integer, optionsWizardStepCallback1);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.controller.restoreMainWindow();
    }
}
