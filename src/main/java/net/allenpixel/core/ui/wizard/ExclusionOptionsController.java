package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.ExclusionWizardSettings;
import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.exceptions.ClassFileLoadException;
import net.allenpixel.core.exceptions.FacetClassNotFoundException;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.rename.RootPackageNode;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.core.ui.dialog.MessageBoxDialog;
import net.allenpixel.core.ui.dialog.NameExclusionsDialog;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.SystemEnvironmentConstants;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;
import java.util.List;

public abstract class ExclusionOptionsController implements HelperDialogMarker {
    public ObfuscateOptions obfuscateOptions;
    public FacetMainWindow mainWindow;
    public RootPackageNode rootPackage;
    public ScriptEnvironment scriptEnvironment;
    public final ExclusionWizardSettings exclusionSettings;

    public abstract void onOptionsResult(int ba) throws FacetException, IOException;

    public ExclusionOptionsController(FacetMainWindow facetMainWindow, RootPackageNode rootPackageNode1, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        this.mainWindow = facetMainWindow;
        this.rootPackage = rootPackageNode1;
        this.scriptEnvironment = scriptEnvironment1;
        facetMainWindow.setEnabled(false);
        facetMainWindow.setBusy(true);
        this.exclusionSettings = ExclusionWizardSettings.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        this.showNameExclusionsDialog();
    }

    public abstract String getOperationName();

    public void onNameExclusionsResult(int ba, DialogCallback dialogCallback1) {
        if (ba == 1) {
            this.obfuscateOptions = new ObfuscateOptions(SystemEnvironmentConstants.USER_DIR, this.getOptionsFileName());
            this.exclusionSettings.saveToFile(SystemEnvironmentConstants.USER_DIR, "Facet_EX.ser");
            this.showOptionsDialog("Facet - " + this.getOperationName() + " Options", this.mainWindow, this.obfuscateOptions, dialogCallback1);
        }
    }

    public final void restoreMainWindow() {
        this.mainWindow.setEnabled(true);
        this.mainWindow.toFront();
        this.mainWindow.setBusy(false);
    }

    public final void showNameExclusionsDialog() throws FacetException, IOException {
        OptionsDialogCallback optionsDialogCallback1 = new OptionsDialogCallback(this);
        List list1 = null;

        try {
            list1 = this.mainWindow.collectEntryPointClasses();
        } catch (FacetClassNotFoundException facetClassNotFoundException) {
            new MessageBoxDialog(
                    this.mainWindow,
                    "Classpath Error",
                    "Error while determining classes with main methods : Class '" + FacetUtils.slashesToDots(facetClassNotFoundException.getClassName()) + "' not found."
            );
        } catch (ClassFileLoadException classFileLoadException) {
            new MessageBoxDialog(
                    this.mainWindow, "File Error", "Error while determining classes with main methods : '" + classFileLoadException.getMessage() + "'"
            );
        }

        new NameExclusionsDialog(
                "Facet - " + this.getOperationName() + " Name Exclusions",
                this.mainWindow,
                this.exclusionSettings,
                this.rootPackage,
                list1,
                this.scriptEnvironment,
                optionsDialogCallback1
        );
    }

    public abstract void showOptionsDialog(String string, FacetMainWindow facetMainWindow, ObfuscateOptions obfuscateOptions1, DialogCallback dialogCallback1);

    public abstract String getOptionsFileName();
}
