package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ExclusionDialogCallback extends CallbackAdapter {
    public final TrimExclusionsBaseDialog dialog;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.dialog.showDefaultCursor();
    }

    public ExclusionDialogCallback(TrimExclusionsBaseDialog trimExclusionsBaseDialog) {
        this.dialog = trimExclusionsBaseDialog;
    }
}
