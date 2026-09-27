package net.allenpixel.core.ui.wizard;

import net.allenpixel.GuiResources;
import net.allenpixel.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.core.config.TrimExcludeSettings;
import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.exceptions.ClassFileLoadException;
import net.allenpixel.core.exceptions.FacetClassNotFoundException;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.OperationStatusCallback;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.DeleteAttributesDialog;
import net.allenpixel.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.core.ui.dialog.MessageBoxDialog;
import net.allenpixel.core.ui.dialog.TrimExclusionsDialog;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.SystemEnvironmentConstants;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;
import java.util.List;

public class TrimWizardController implements HelperDialogMarker {
    public final TrimOptions trimOptions = new TrimOptions(SystemEnvironmentConstants.USER_DIR);
    public FacetMainWindow mainWindow;
    public ClassRepository classRepository;
    public ScriptEnvironment scriptEnvironment;
    public final TrimExcludeSettings trimExcludeSettings;

    public void onTrimExclusionsClosed(int ba, DialogCallback dialogCallback1) {
        if (ba == 1) {
            this.trimExcludeSettings.saveToFile(SystemEnvironmentConstants.USER_DIR, "Facet_TEX.ser");
            this.showTrimOptionsDialog(this.mainWindow, this.trimOptions, dialogCallback1);
        }
    }

    public void restoreMainWindow() {
        this.mainWindow.setEnabled(true);
        this.mainWindow.toFront();
        this.mainWindow.setBusy(false);
    }

    public void showTrimOptionsDialog(FacetMainWindow facetMainWindow, TrimOptions trimOptions1, DialogCallback dialogCallback1) {
        new DeleteAttributesDialog(
                "Facet - Trim Options", "OK", GuiResources.getTooltipText("PERFORM_TRIM"), facetMainWindow, trimOptions1, dialogCallback1
        );
    }

    public void onTrimOptionsClosed(TrimOptions trimOptions1, int ba) throws FacetException, IOException {
        trimOptions1.saveToFile(SystemEnvironmentConstants.USER_DIR);
        if (ba == 1) {
            this.restoreMainWindow();
            this.mainWindow.startTrim(this.trimExcludeSettings.getEntryList(), trimOptions1, this.scriptEnvironment, (OperationStatusCallback) null);
        } else {
            this.showTrimExclusionsDialog();
        }
    }

    public TrimWizardController(FacetMainWindow facetMainWindow, ClassRepository classRepository1, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        this.mainWindow = facetMainWindow;
        this.classRepository = classRepository1;
        this.scriptEnvironment = scriptEnvironment1;
        facetMainWindow.setEnabled(false);
        facetMainWindow.setBusy(true);
        this.trimExcludeSettings = TrimExcludeSettings.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        this.showTrimExclusionsDialog();
    }

    public void showTrimExclusionsDialog() throws FacetException, IOException {
        TrimWizardMainClassCallback trimWizardMainClassCallback = new TrimWizardMainClassCallback(this);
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

        new TrimExclusionsDialog(
                this.mainWindow, list1, this.trimExcludeSettings, this.classRepository, this.trimOptions, this.scriptEnvironment, trimWizardMainClassCallback
        );
    }
}
