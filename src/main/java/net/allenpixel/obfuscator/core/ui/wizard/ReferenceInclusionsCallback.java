package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ReferenceInclusionsCallback extends CallbackAdapter {
    public final ObfuscateWizardFlow wizardFlow;

    public void onReferenceInclusionsResult(Integer integer) throws LiraException, IOException {
        ObfuscateWizardFlow.accessOnReferenceInclusionsResult(this.wizardFlow, integer);
    }

    public ReferenceInclusionsCallback(ObfuscateWizardFlow obfuscateWizardFlow) {
        this.wizardFlow = obfuscateWizardFlow;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizardFlow.restoreMainWindow();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onReferenceInclusionsResult((Integer) object);
    }
}
