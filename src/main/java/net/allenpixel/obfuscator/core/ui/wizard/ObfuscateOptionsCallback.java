package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ObfuscateOptionsCallback extends CallbackAdapter {
    public final ObfuscateWizardFlow wizardFlow;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizardFlow.restoreMainWindow();
    }

    public void onObfuscateOptionsResult(Integer integer) throws LiraException, IOException {
        this.wizardFlow.onOptionsResult(integer);
    }

    public ObfuscateOptionsCallback(ObfuscateWizardFlow obfuscateWizardFlow) {
        this.wizardFlow = obfuscateWizardFlow;
    }

    @Override
    public void onDialogResult_v(Object object1, Object object) throws LiraException, IOException {
        Integer integer = (Integer) object;
        this.onObfuscateOptionsResult(integer);
    }
}
