package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperStepCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperStepCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onScriptDialogResult((Integer) object);
    }

    public void onScriptDialogResult(Integer integer) {
        ScriptHelperWizard.accessOnScriptDialogResult(this.wizard, integer);
    }
}
