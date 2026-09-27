package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperObfuscateCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onObfuscateOptionsResult((ObfuscateOptions) object, (Integer) object1);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperObfuscateCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    public void onObfuscateOptionsResult(ObfuscateOptions obfuscateOptions1, Integer integer) throws FacetException, IOException {
        BuildHelperWizard.accessOnObfuscateOptionsResult(this.wizard, obfuscateOptions1, integer);
    }
}
