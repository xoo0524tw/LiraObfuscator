package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperTrimExcludeCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperTrimExcludeCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onTrimExclusionsResult((Integer) object);
    }

    public void onTrimExclusionsResult(Integer integer) {
        BuildHelperWizard.accessOnTrimExclusionsResult(this.wizard, integer);
    }
}
