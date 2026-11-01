package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperStepCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperStepCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onScriptDialogResult((Integer) object);
    }

    public void onScriptDialogResult(Integer integer) {
        ScriptHelperWizard.accessOnScriptDialogResult(this.wizard, integer);
    }
}
