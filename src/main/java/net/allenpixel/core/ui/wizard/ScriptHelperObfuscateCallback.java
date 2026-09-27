package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperObfuscateCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onObfuscateOptionsResult((ObfuscateOptions) object, (Integer) object1);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperObfuscateCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    public void onObfuscateOptionsResult(ObfuscateOptions obfuscateOptions1, Integer integer) throws FacetException, IOException {
        ScriptHelperWizard.accessOnObfuscateOptionsResult(this.wizard, obfuscateOptions1, integer);
    }
}
