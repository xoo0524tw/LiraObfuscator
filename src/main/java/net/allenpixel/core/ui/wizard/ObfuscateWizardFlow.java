package net.allenpixel.core.ui.wizard;

import net.allenpixel.GuiResources;
import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.config.ReferenceObfIncludeStore;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.rename.RootPackageNode;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.OperationStatusCallback;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.InclusionParametersDialog;
import net.allenpixel.core.ui.dialog.ObfuscateOptionsDialog;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.SystemEnvironmentConstants;

import java.io.IOException;
import java.util.List;

public class ObfuscateWizardFlow extends ExclusionOptionsController {
    public ReferenceObfIncludeStore referenceIncludeStore;

    public void onReferenceInclusionsResult(int ba) throws FacetException, IOException {
        this.referenceIncludeStore.saveToFile(SystemEnvironmentConstants.USER_DIR, "Facet_OB_REF.ser");
        if (ba == 1) {
            this.restoreMainWindow();
            FacetMainWindow facetMainWindow = super.mainWindow;
            List list1 = super.exclusionSettings.getEntryList();
            List list2;
            ObfuscateOptions obfuscateOptions1;
            if (this.referenceIncludeStore == null) {
                list2 = null;
                obfuscateOptions1 = super.obfuscateOptions;
            } else {
                list2 = this.referenceIncludeStore.getEntryList();
                obfuscateOptions1 = super.obfuscateOptions;
            }

            facetMainWindow.startObfuscation(list1, list2, obfuscateOptions1, super.scriptEnvironment, (OperationStatusCallback) null);
        } else if (ba == 2 || ba == 5) {
            ObfuscateOptionsCallback obfuscateOptionsCallback = new ObfuscateOptionsCallback(this);
            this.showOptionsDialog(
                    "Facet - " + this.getOperationName() + " Options", super.mainWindow, super.obfuscateOptions, obfuscateOptionsCallback
            );
        }
    }

    @Override
    public String getOperationName() {
        return "Obfuscate";
    }

    @Override
    public void showOptionsDialog(String string, FacetMainWindow facetMainWindow, ObfuscateOptions obfuscateOptions1, DialogCallback dialogCallback1) {
        new ObfuscateOptionsDialog(
                string,
                GuiResources.getTooltipText("PERFORM_OBFUSCATE"),
                facetMainWindow,
                obfuscateOptions1,
                super.exclusionSettings,
                super.scriptEnvironment,
                dialogCallback1
        );
    }

    public void showReferenceInclusionsDialog(FacetMainWindow facetMainWindow, DialogCallback dialogCallback1) throws FacetException, IOException {
        this.referenceIncludeStore = ReferenceObfIncludeStore.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        new InclusionParametersDialog(
                "Facet - Reference Obfuscation Inclusions", facetMainWindow, this.referenceIncludeStore, super.scriptEnvironment, dialogCallback1
        );
    }

    @Override
    public String getOptionsFileName() {
        return "Facet_SO.ser";
    }

    public static void accessOnReferenceInclusionsResult(ObfuscateWizardFlow obfuscateWizardFlow, Integer integer) throws FacetException, IOException {
        obfuscateWizardFlow.onReferenceInclusionsResult(integer);
    }

    @Override
    public void onOptionsResult(int ba) throws FacetException, IOException {
        if (ba == 1) {
            super.obfuscateOptions.saveToFile(SystemEnvironmentConstants.USER_DIR);
            if (super.obfuscateOptions.aj == 1) {
                ReferenceInclusionsCallback referenceInclusionsCallback = new ReferenceInclusionsCallback(this);
                this.showReferenceInclusionsDialog(super.mainWindow, referenceInclusionsCallback);
            } else {
                this.referenceIncludeStore = null;
                this.restoreMainWindow();
                FacetMainWindow facetMainWindow = super.mainWindow;
                List list1 = super.exclusionSettings.getEntryList();
                Object object = null;
                ScriptEnvironment scriptEnvironment1 = super.scriptEnvironment;
                ObfuscateOptions obfuscateOptions1 = super.obfuscateOptions;
                facetMainWindow.startObfuscation(list1, (List) null, obfuscateOptions1, scriptEnvironment1, (OperationStatusCallback) object);
            }
        } else {
            this.showNameExclusionsDialog();
        }
    }

    public ObfuscateWizardFlow(FacetMainWindow facetMainWindow, RootPackageNode rootPackageNode1, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        super(facetMainWindow, rootPackageNode1, scriptEnvironment1);
    }
}
