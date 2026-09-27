package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptTrimExcludeCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onTrimExcludeResult((Integer) object);
    }

    public void onTrimExcludeResult(Integer integer) {
        ScriptHelperWizard.accessOnTrimExcludeResult(this.wizard, integer);
    }

    public ScriptTrimExcludeCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
