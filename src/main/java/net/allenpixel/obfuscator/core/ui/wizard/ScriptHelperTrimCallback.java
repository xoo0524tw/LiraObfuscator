package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.config.TrimOptions;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperTrimCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    public ScriptHelperTrimCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public void onTrimOptionsResult(TrimOptions trimOptions1, Integer integer) throws LiraException, IOException {
        ScriptHelperWizard.accessOnTrimOptionsResult(this.wizard, trimOptions1, integer);
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onTrimOptionsResult((TrimOptions) object, (Integer) object1);
    }
}
