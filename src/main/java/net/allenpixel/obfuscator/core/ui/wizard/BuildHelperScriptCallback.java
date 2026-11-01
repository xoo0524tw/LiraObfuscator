package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperScriptCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;
    private static final String HELPER_TITLE = "Build Helper";

    public void showEquivalentScript() {
        BuildHelperWizard.accessShowScriptDialog(this.wizard, this.wizard.buildEquivalentScript(HELPER_TITLE, this.wizard.inputRoots));
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.showEquivalentScript();
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public BuildHelperScriptCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }
}
