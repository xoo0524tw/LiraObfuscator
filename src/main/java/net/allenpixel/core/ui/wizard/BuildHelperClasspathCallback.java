package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class BuildHelperClasspathCallback extends CallbackAdapter {
    public final BuildHelperWizard wizard;

    public void onClasspathResult(FacetClasspath facetClasspath, Integer integer) {
        BuildHelperWizard.accessOnClasspathResult(this.wizard, facetClasspath, integer);
    }

    public BuildHelperClasspathCallback(BuildHelperWizard buildHelperWizard) {
        this.wizard = buildHelperWizard;
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.wizard.finishWizard();
    }

    @Override
    public void onDialogResult_v(Object object, Object object1) throws FacetException, IOException {
        this.onClasspathResult((FacetClasspath) object, (Integer) object1);
    }
}
