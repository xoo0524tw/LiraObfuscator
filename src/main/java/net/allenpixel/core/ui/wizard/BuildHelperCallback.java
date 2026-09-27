package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onScriptDialogResult(Integer integer) {
        BuildHelperWizard.accessOnScriptDialogResult(this.wizard, integer);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onScriptDialogResult((Integer) object);
    }

    public BuildHelperCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
