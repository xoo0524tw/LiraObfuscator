package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.config.TrimOptions;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperTrimOptionsCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public BuildHelperTrimOptionsCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onTrimOptionsResult((TrimOptions) object, (Integer) object1);
    }

    public void onTrimOptionsResult(TrimOptions trimOptions1, Integer integer) throws LiraException, IOException {
        BuildHelperWizard.accessOnTrimOptionsResult(this.wizard, trimOptions1, integer);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }
}
