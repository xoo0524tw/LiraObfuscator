package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperScriptCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;
    private static final String HELPER_TITLE = "Build Helper";

    public void showEquivalentScript() {
        BuildHelperWizard.accessShowScriptDialog(this.wizard, this.wizard.buildEquivalentScript(HELPER_TITLE, this.wizard.inputRoots));
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.showEquivalentScript();
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperScriptCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
