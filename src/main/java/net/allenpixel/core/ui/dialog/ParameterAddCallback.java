package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ParameterAddCallback extends CallbackAdapter {
    public final ParameterListDialog parameterListDialog;

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onParameterTypeChosen((String) object);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
    }

    public void onParameterTypeChosen(String string) throws FacetException, IOException {
        ExclusionParamAddCallback exclusionParamAddCallback = new ExclusionParamAddCallback(this);
        ExclusionParamAddCallback exclusionParamAddCallback1 = exclusionParamAddCallback;
        this.parameterListDialog.openParameterEditor(string, (String) null, exclusionParamAddCallback1);
    }

    public ParameterAddCallback(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }
}
