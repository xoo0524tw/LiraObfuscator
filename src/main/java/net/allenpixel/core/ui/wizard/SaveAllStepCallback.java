package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.File;
import java.io.IOException;

public class SaveAllStepCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    public void onSaveAllResult(File file1, Integer integer) throws FacetException, IOException {
        ScriptHelperWizard.accessOnSaveAllResult(this.wizard, file1, integer);
    }

    public SaveAllStepCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onSaveAllResult((File) object, (Integer) object1);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }
}
