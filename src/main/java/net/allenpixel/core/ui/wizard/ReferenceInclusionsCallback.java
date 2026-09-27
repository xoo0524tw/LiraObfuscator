package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ReferenceInclusionsCallback extends CallbackAdapter {
    public final ObfuscateWizardFlow wizardFlow;

    public void onReferenceInclusionsResult(Integer integer) throws FacetException, IOException {
        ObfuscateWizardFlow.accessOnReferenceInclusionsResult(this.wizardFlow, integer);
    }

    public ReferenceInclusionsCallback(ObfuscateWizardFlow obfuscateWizardFlow) {
        this.wizardFlow = obfuscateWizardFlow;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizardFlow.restoreMainWindow();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }
}
