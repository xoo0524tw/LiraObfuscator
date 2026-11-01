package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;

import java.io.IOException;

public class ParameterAddCallback extends CallbackAdapter {
    public final ParameterListDialog parameterListDialog;

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.onParameterTypeChosen((String) object);
    }

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
    }

    public void onParameterTypeChosen(String string) throws LiraException, IOException {
        ExclusionParamAddCallback exclusionParamAddCallback = new ExclusionParamAddCallback(this);
        ExclusionParamAddCallback exclusionParamAddCallback1 = exclusionParamAddCallback;
        this.parameterListDialog.openParameterEditor(string, (String) null, exclusionParamAddCallback1);
    }

    public ParameterAddCallback(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }
}
