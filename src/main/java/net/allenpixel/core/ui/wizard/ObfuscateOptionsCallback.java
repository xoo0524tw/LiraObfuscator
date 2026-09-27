package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ObfuscateOptionsCallback extends CallbackAdapter {
    public final ObfuscateWizardFlow wizardFlow;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizardFlow.restoreMainWindow();
    }

    public void onObfuscateOptionsResult(Integer integer) throws FacetException, IOException {
        this.wizardFlow.onOptionsResult(integer);
    }

    public ObfuscateOptionsCallback(ObfuscateWizardFlow obfuscateWizardFlow) {
        this.wizardFlow = obfuscateWizardFlow;
    }

    @Override
    public void onDialogResult_v(Object object1, Object object) throws FacetException, IOException {
        Integer integer = (Integer) object;
        this.onObfuscateOptionsResult(integer);
    }
}
