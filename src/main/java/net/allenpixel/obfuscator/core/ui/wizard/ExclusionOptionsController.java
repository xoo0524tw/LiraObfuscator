package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.config.ExclusionWizardSettings;
import net.allenpixel.obfuscator.core.config.ObfuscateOptions;
import net.allenpixel.obfuscator.core.exceptions.ClassFileLoadException;
import net.allenpixel.obfuscator.core.exceptions.LiraClassNotFoundException;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.rename.RootPackageNode;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.obfuscator.core.ui.dialog.MessageBoxDialog;
import net.allenpixel.obfuscator.core.ui.dialog.NameExclusionsDialog;
import net.allenpixel.obfuscator.core.util.DialogCallback;
import net.allenpixel.obfuscator.core.util.SystemEnvironmentConstants;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;
import java.util.List;

public abstract class ExclusionOptionsController implements HelperDialogMarker {
    public ObfuscateOptions obfuscateOptions;
    public LiraMainWindow mainWindow;
    public RootPackageNode rootPackage;
    public ScriptEnvironment scriptEnvironment;
    public final ExclusionWizardSettings exclusionSettings;

    public abstract void onOptionsResult(int ba) throws LiraException, IOException;

    public ExclusionOptionsController(LiraMainWindow liraMainWindow, RootPackageNode rootPackageNode1, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        this.mainWindow = liraMainWindow;
        this.rootPackage = rootPackageNode1;
        this.scriptEnvironment = scriptEnvironment1;
        liraMainWindow.setEnabled(false);
        liraMainWindow.setBusy(true);
        this.exclusionSettings = ExclusionWizardSettings.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        this.showNameExclusionsDialog();
    }

    public abstract String getOperationName();

    public void onNameExclusionsResult(int ba, DialogCallback dialogCallback1) {
        if (ba == 1) {
            this.obfuscateOptions = new ObfuscateOptions(SystemEnvironmentConstants.USER_DIR, this.getOptionsFileName());
            this.exclusionSettings.saveToFile(SystemEnvironmentConstants.USER_DIR, "Lira_EX.ser");
            this.showOptionsDialog("Lira - " + this.getOperationName() + " Options", this.mainWindow, this.obfuscateOptions, dialogCallback1);
        }
    }

    public final void restoreMainWindow() {
        this.mainWindow.setEnabled(true);
        this.mainWindow.toFront();
        this.mainWindow.setBusy(false);
    }

    public final void showNameExclusionsDialog() throws LiraException, IOException {
        OptionsDialogCallback optionsDialogCallback1 = new OptionsDialogCallback(this);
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

        new NameExclusionsDialog(
                "Lira - " + this.getOperationName() + " Name Exclusions",
                this.mainWindow,
                this.exclusionSettings,
                this.rootPackage,
                list1,
                this.scriptEnvironment,
                optionsDialogCallback1
        );
    }

    public abstract void showOptionsDialog(String string, LiraMainWindow liraMainWindow, ObfuscateOptions obfuscateOptions1, DialogCallback dialogCallback1);

    public abstract String getOptionsFileName();
}
