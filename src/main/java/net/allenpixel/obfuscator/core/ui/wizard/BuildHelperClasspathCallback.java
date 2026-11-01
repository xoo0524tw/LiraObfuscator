package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.classfile.hierarchy.LiraClasspath;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperClasspathCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onClasspathResult(LiraClasspath liraClasspath, Integer integer) {
        BuildHelperWizard.accessOnClasspathResult(this.wizard, liraClasspath, integer);
    }

    public BuildHelperClasspathCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onClasspathResult((LiraClasspath) object, (Integer) object1);
    }
}
