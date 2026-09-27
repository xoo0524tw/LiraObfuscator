package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class ScriptHelperCallback extends CallbackAdapter {
    public final ScriptHelperWizard wizard;

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onClasspathResult((FacetClasspath) object, (Integer) object1);
    }

    public void onClasspathResult(FacetClasspath facetClasspath, Integer integer) {
        ScriptHelperWizard.accessOnClasspathResult(this.wizard, facetClasspath, integer);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    public ScriptHelperCallback(ScriptHelperWizard scriptHelperWizard) {
        this.wizard = scriptHelperWizard;
    }
}
