package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.CallbackAdapter;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;

import java.io.IOException;

public class HelperChoiceCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.setBusy(false);
        this.mainWindow.restoreDefaultCursor();
    }

    @Override
    public void onDialogResult(Object object) throws LiraException, IOException {
        this.startChosenHelper((Integer) object);
    }

    public void startChosenHelper(int ba) {
        this.mainWindow.restoreDefaultCursor();
        if (ba == 1) {
            ScriptEnvironment scriptEnvironment1 = this.mainWindow.createScriptEnvironment();
            new BuildHelperWizard(this.mainWindow, scriptEnvironment1, LiraMainWindow.getUserPreferences(this.mainWindow));
        } else if (ba == 2) {
            new OpenDialogHelper(this.mainWindow, LiraMainWindow.getUserPreferences(this.mainWindow));
        }
    }

    public HelperChoiceCallback(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }
}
