package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ParamDialogCallback extends CallbackAdapter {
    public final ParameterListDialog parameterListDialog;

    public void onParameterEdited(String string) throws FacetException, IOException {
        this.parameterListDialog.updateEditedParameter(string);
        this.parameterListDialog.onParametersChanged();
        this.parameterListDialog.toFront();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.onParameterEdited((String) object);
    }

    public ParamDialogCallback(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.parameterListDialog.toFront();
    }
}
