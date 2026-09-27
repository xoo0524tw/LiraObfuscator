package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class StackTraceClasspathCallback extends CallbackAdapter {
    public final StackTraceTranslateDialog translateDialog;

    public void onClasspathSelected(FacetClasspath facetClasspath) {
        if (facetClasspath != null) {
            FacetClasspath facetClasspath1 = facetClasspath;
            this.translateDialog.bytecodePathFld.setText(facetClasspath1.getClasspath());
            this.translateDialog.bytecodePathFld.setCaretPosition(0);
        }
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onClasspathSelected((FacetClasspath) object);
    }

    public StackTraceClasspathCallback(StackTraceTranslateDialog stackTraceTranslateDialog) {
        this.translateDialog = stackTraceTranslateDialog;
    }
}
