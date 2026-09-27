package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class NameExclusionsStepCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public void onNameExclusionsResult(Integer integer) {
        BuildHelperWizard.accessOnNameExclusionsResult(this.wizard, integer);
    }

    public NameExclusionsStepCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onNameExclusionsResult((Integer) object);
    }
}
