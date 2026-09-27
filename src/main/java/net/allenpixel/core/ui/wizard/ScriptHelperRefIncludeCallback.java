package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperRefIncludeCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperRefIncludeCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    public void onReferenceInclusionsResult(Integer integer) throws FacetException, IOException {
        this.wizard.onReferenceInclusionsResult(integer);
    }
}
