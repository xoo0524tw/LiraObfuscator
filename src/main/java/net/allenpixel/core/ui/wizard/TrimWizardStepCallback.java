package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class TrimWizardStepCallback extends CallbackAdapter {
    public final TrimWizardMainClassCallback parentCallback;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.handleTrimOptionsResult((TrimOptions) object, (Integer) object1);
    }

    public void handleTrimOptionsResult(TrimOptions trimOptions1, Integer integer) throws FacetException, IOException {
        this.parentCallback.controller.onTrimOptionsClosed(trimOptions1, integer);
    }

    public TrimWizardStepCallback(TrimWizardMainClassCallback trimWizardMainClassCallback) {
        this.parentCallback = trimWizardMainClassCallback;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.parentCallback.controller.restoreMainWindow();
    }
}
