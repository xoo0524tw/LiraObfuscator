package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperIntroCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public BuildHelperIntroCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    public void onIntroResult() {
        BuildHelperWizard.accessShowClasspathStep(this.wizard);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onIntroResult();
    }
}
