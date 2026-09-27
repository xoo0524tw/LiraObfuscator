package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperStepCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onReferenceInclusionsResult(Integer integer) throws FacetException, IOException {
        this.wizard.onReferenceInclusionsResult(integer);
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperStepCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
