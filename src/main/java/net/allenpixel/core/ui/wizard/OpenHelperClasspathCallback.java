package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.CallbackAdapter;

import java.io.IOException;

public class OpenHelperClasspathCallback extends CallbackAdapter {
    public final OpenDialogHelper openHelper;

    public OpenHelperClasspathCallback(OpenDialogHelper openDialogHelper) {
        this.openHelper = openDialogHelper;
    }

    public void onClasspathResult(Integer integer) {
        OpenDialogHelper.accessOnClasspathResult(this.openHelper, integer);
    }

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.openHelper.finishHelper();
    }

    @Override
    public void onDialogResult_v(Object object1, Object object) throws FacetException, IOException {
        Integer integer = (Integer) object;
        this.onClasspathResult(integer);
    }
}
