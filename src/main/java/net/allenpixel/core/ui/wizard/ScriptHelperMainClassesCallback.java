package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;
import net.allenpixel.core.util.DialogCallback;

import java.io.IOException;

public class ScriptHelperMainClassesCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onMainClassesFound((DialogCallback) object);
    }

    public void onMainClassesFound(DialogCallback dialogCallback1) throws FacetException, IOException {
        ScriptHelperWizard.accessShowTrimExcludeDialog(this.wizard, dialogCallback1);
    }

    public ScriptHelperMainClassesCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
