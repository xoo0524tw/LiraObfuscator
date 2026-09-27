package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperTrimExcludeCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperTrimExcludeCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onTrimExclusionsResult((Integer) object);
    }

    public void onTrimExclusionsResult(Integer integer) {
        BuildHelperWizard.accessOnTrimExclusionsResult(this.wizard, integer);
    }
}
