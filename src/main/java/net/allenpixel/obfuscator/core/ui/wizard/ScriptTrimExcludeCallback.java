package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptTrimExcludeCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onTrimExcludeResult((Integer) object);
    }

    public void onTrimExcludeResult(Integer integer) {
        ScriptHelperWizard.accessOnTrimExcludeResult(this.wizard, integer);
    }

    public ScriptTrimExcludeCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
