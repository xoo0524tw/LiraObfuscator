package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.CallbackAdapter;
import net.allenpixel.core.ui.FacetMainWindow;

import java.io.IOException;

public class HelperChoiceCallback extends CallbackAdapter {
    public final FacetMainWindow mainWindow;

    @Override
    public void onDialogCancelled() throws FacetException, IOException {
        this.mainWindow.setBusy(false);
        this.mainWindow.restoreDefaultCursor();
    }

    @Override
    public void onDialogResult(Object object) throws FacetException, IOException {
        this.startChosenHelper((Integer) object);
    }

    public void startChosenHelper(int ba) {
        this.mainWindow.restoreDefaultCursor();
        if (ba == 1) {
            ScriptEnvironment scriptEnvironment1 = this.mainWindow.createScriptEnvironment();
            new BuildHelperWizard(this.mainWindow, scriptEnvironment1, FacetMainWindow.getUserPreferences(this.mainWindow));
        } else if (ba == 2) {
            new OpenDialogHelper(this.mainWindow, FacetMainWindow.getUserPreferences(this.mainWindow));
        }
    }

    public HelperChoiceCallback(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }
}
