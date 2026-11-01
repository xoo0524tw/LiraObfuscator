package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onScriptDialogResult(Integer integer) {
        BuildHelperWizard.accessOnScriptDialogResult(this.wizard, integer);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onScriptDialogResult((Integer) object);
    }

    public BuildHelperCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
