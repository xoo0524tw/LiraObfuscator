package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.OperationStatusCallback;

import java.io.IOException;

public class BuildHelperOpeningCallback extends OperationStatusCallback {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperOpeningCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    public void onOpeningInfoResult(Integer integer) throws FacetException, IOException {
        BuildHelperWizard.accessOnOpeningInfoResult(this.wizard, integer);
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onOpeningInfoResult((Integer) object);
    }
}
