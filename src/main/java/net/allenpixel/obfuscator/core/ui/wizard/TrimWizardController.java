package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.obfuscator.core.config.TrimExcludeSettings;
import net.allenpixel.obfuscator.core.config.TrimOptions;
import net.allenpixel.obfuscator.core.exceptions.ClassFileLoadException;
import net.allenpixel.obfuscator.core.exceptions.LiraClassNotFoundException;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.dialog.DeleteAttributesDialog;
import net.allenpixel.obfuscator.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.obfuscator.core.ui.dialog.MessageBoxDialog;
import net.allenpixel.obfuscator.core.ui.dialog.TrimExclusionsDialog;
import net.allenpixel.obfuscator.core.util.DialogCallback;
import net.allenpixel.obfuscator.core.util.SystemEnvironmentConstants;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;
import java.util.List;

public class TrimWizardController implements HelperDialogMarker {
    public final TrimOptions trimOptions = new TrimOptions(SystemEnvironmentConstants.USER_DIR);
    public LiraMainWindow mainWindow;
    public ClassRepository classRepository;
    public ScriptEnvironment scriptEnvironment;
    public final TrimExcludeSettings trimExcludeSettings;

    public void onTrimExclusionsClosed(int ba, DialogCallback dialogCallback1) {
        if (ba == 1) {
            this.trimExcludeSettings.saveToFile(SystemEnvironmentConstants.USER_DIR, "Lira_TEX.ser");
            this.showTrimOptionsDialog(this.mainWindow, this.trimOptions, dialogCallback1);
        }
    }

    public void restoreMainWindow() {
        this.mainWindow.setEnabled(true);
        this.mainWindow.toFront();
        this.mainWindow.setBusy(false);
    }

    public void showTrimOptionsDialog(LiraMainWindow liraMainWindow, TrimOptions trimOptions1, DialogCallback dialogCallback1) {
        new DeleteAttributesDialog(
                "Lira - Trim Options", "OK", GuiResources.getTooltipText("PERFORM_TRIM"), liraMainWindow, trimOptions1, dialogCallback1
        );
    }

    public void onTrimOptionsClosed(TrimOptions trimOptions1, int ba) throws LiraException, IOException {
        trimOptions1.saveToFile(SystemEnvironmentConstants.USER_DIR);
        if (ba == 1) {
            this.restoreMainWindow();
            this.mainWindow.startTrim(this.trimExcludeSettings.getEntryList(), trimOptions1, this.scriptEnvironment, (OperationStatusCallback) null);
        } else {
            this.showTrimExclusionsDialog();
        }
    }

    public TrimWizardController(LiraMainWindow liraMainWindow, ClassRepository classRepository1, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        this.mainWindow = liraMainWindow;
        this.classRepository = classRepository1;
        this.scriptEnvironment = scriptEnvironment1;
        liraMainWindow.setEnabled(false);
        liraMainWindow.setBusy(true);
        this.trimExcludeSettings = TrimExcludeSettings.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        this.showTrimExclusionsDialog();
    }

    public void showTrimExclusionsDialog() throws LiraException, IOException {
        TrimWizardMainClassCallback trimWizardMainClassCallback = new TrimWizardMainClassCallback(this);
        List list1 = null;

        try {
            list1 = this.mainWindow.collectEntryPointClasses();
        } catch (LiraClassNotFoundException liraClassNotFoundException) {
            new MessageBoxDialog(
                    this.mainWindow,
                    "Classpath Error",
                    "Error while determining classes with main methods : Class '" + LiraUtils.slashesToDots(liraClassNotFoundException.getClassName()) + "' not found."
            );
        } catch (ClassFileLoadException classFileLoadException) {
            new MessageBoxDialog(
                    this.mainWindow, "File Error", "Error while determining classes with main methods : '" + classFileLoadException.getMessage() + "'"
            );
        }

        new TrimExclusionsDialog(
                this.mainWindow, list1, this.trimExcludeSettings, this.classRepository, this.trimOptions, this.scriptEnvironment, trimWizardMainClassCallback
        );
    }
}
