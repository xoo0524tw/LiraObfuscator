package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.io.IOException;

public class ScriptHelperMainClassesCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onMainClassesFound((DialogCallback) object);
    }

    public void onMainClassesFound(DialogCallback dialogCallback1) throws LiraException, IOException {
        ScriptHelperWizard.accessShowTrimExcludeDialog(this.wizard, dialogCallback1);
    }

    public ScriptHelperMainClassesCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
