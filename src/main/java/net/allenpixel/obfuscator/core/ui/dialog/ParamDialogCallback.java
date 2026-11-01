package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ParamDialogCallback extends CallbackAdapter {
    public final ParameterListDialog parameterListDialog;

    public void onParameterEdited(String string) throws LiraException, IOException {
        this.parameterListDialog.updateEditedParameter(string);
        this.parameterListDialog.onParametersChanged();
        this.parameterListDialog.toFront();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onParameterEdited((String) object);
    }

    public ParamDialogCallback(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.parameterListDialog.toFront();
    }
}
