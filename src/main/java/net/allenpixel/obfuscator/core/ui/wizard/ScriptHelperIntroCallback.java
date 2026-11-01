package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperIntroCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    public void onIntroResult() {
        ScriptHelperWizard.accessShowClasspathStep(this.wizard);
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onIntroResult();
    }

    public ScriptHelperIntroCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }
}
