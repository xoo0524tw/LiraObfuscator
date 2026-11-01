package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class NameExclusionsStepCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public void onNameExclusionsResult(Integer integer) {
        BuildHelperWizard.accessOnNameExclusionsResult(this.wizard, integer);
    }

    public NameExclusionsStepCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onNameExclusionsResult((Integer) object);
    }
}
