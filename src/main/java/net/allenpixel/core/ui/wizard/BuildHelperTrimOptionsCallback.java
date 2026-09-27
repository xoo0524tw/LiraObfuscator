package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperTrimOptionsCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public BuildHelperTrimOptionsCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onTrimOptionsResult((TrimOptions) object, (Integer) object1);
    }

    public void onTrimOptionsResult(TrimOptions trimOptions1, Integer integer) throws FacetException, IOException {
        BuildHelperWizard.accessOnTrimOptionsResult(this.wizard, trimOptions1, integer);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }
}
