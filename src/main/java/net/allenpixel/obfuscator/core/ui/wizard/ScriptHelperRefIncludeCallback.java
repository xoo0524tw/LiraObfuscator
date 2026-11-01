package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperRefIncludeCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperRefIncludeCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    public void onReferenceInclusionsResult(Integer integer) throws LiraException, IOException {
        this.wizard.onReferenceInclusionsResult(integer);
    }
}
