package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.File;
import java.io.IOException;

public class BuildHelperSaveDialogCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws LiraException, IOException {
        this.onSaveDirectoryResult((File) object, (Integer) object1);
    }

    public BuildHelperSaveDialogCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    public void onSaveDirectoryResult(File file1, Integer integer) {
        BuildHelperWizard.accessOnSaveDirectoryResult(this.wizard, file1, integer);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.wizard.finishWizard();
    }
}
