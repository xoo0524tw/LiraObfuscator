package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperStepCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onReferenceInclusionsResult(Integer integer) throws LiraException, IOException {
        this.wizard.onReferenceInclusionsResult(integer);
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperStepCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
