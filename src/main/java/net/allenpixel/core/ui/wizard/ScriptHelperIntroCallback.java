package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperIntroCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    public void onIntroResult() {
        ScriptHelperWizard.accessShowClasspathStep(this.wizard);
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onIntroResult();
    }

    public ScriptHelperIntroCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }
}
