package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ExclusionDialogCallback extends CallbackAdapter {
    public final TrimExclusionsBaseDialog dialog;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.dialog.showDefaultCursor();
    }

    public ExclusionDialogCallback(TrimExclusionsBaseDialog trimExclusionsBaseDialog) {
        this.dialog = trimExclusionsBaseDialog;
    }
}
