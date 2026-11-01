package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class OptionsWizardStepCallback extends CallbackAdapter {
    public final OptionsDialogCallback optionsDialogCallback;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.optionsDialogCallback.controller.restoreMainWindow();
    }

    @Override
    public void onDialogResult_v(Object object1, Object object) throws LiraException, IOException {
        Integer integer = (Integer) object;
        this.onOptionsResult(integer);
    }

    public void onOptionsResult(Integer integer) throws LiraException, IOException {
        this.optionsDialogCallback.controller.onOptionsResult(integer);
    }

    public OptionsWizardStepCallback(OptionsDialogCallback optionsDialogCallback1) {
        this.optionsDialogCallback = optionsDialogCallback1;
    }
}
