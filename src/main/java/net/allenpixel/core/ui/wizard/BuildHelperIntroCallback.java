package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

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
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onIntroResult();
    }
}
