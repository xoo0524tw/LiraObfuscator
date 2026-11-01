package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.classfile.hierarchy.LiraClasspath;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onClasspathResult((LiraClasspath) object, (Integer) object1);
    }

    public void onClasspathResult(LiraClasspath liraClasspath, Integer integer) {
        ScriptHelperWizard.accessOnClasspathResult(this.wizard, liraClasspath, integer);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
