package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.core.config.ObfuscateOptions;
import net.allenpixel.obfuscator.core.config.ReferenceObfIncludeStore;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.rename.RootPackageNode;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.dialog.InclusionParametersDialog;
import net.allenpixel.obfuscator.core.ui.dialog.ObfuscateOptionsDialog;
import net.allenpixel.obfuscator.core.util.DialogCallback;
import net.allenpixel.obfuscator.core.util.SystemEnvironmentConstants;

import java.io.IOException;
import java.util.List;

public class ObfuscateWizardFlow extends ExclusionOptionsController {
    public ReferenceObfIncludeStore referenceIncludeStore;

    public void onReferenceInclusionsResult(int ba) throws LiraException, IOException {
        this.referenceIncludeStore.saveToFile(SystemEnvironmentConstants.USER_DIR, "Lira_OB_REF.ser");
        if (ba == 1) {
            this.restoreMainWindow();
            LiraMainWindow liraMainWindow = super.mainWindow;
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

            liraMainWindow.startObfuscation(list1, list2, obfuscateOptions1, super.scriptEnvironment, (OperationStatusCallback) null);
        } else if (ba == 2 || ba == 5) {
            ObfuscateOptionsCallback obfuscateOptionsCallback = new ObfuscateOptionsCallback(this);
            this.showOptionsDialog(
                    "Lira - " + this.getOperationName() + " Options", super.mainWindow, super.obfuscateOptions, obfuscateOptionsCallback
            );
        }
    }

    @Override
    public String getOperationName() {
        return "Obfuscate";
    }

    @Override
    public void showOptionsDialog(String string, LiraMainWindow liraMainWindow, ObfuscateOptions obfuscateOptions1, DialogCallback dialogCallback1) {
        new ObfuscateOptionsDialog(
                string,
                GuiResources.getTooltipText("PERFORM_OBFUSCATE"),
                liraMainWindow,
                obfuscateOptions1,
                super.exclusionSettings,
                super.scriptEnvironment,
                dialogCallback1
        );
    }

    public void showReferenceInclusionsDialog(LiraMainWindow liraMainWindow, DialogCallback dialogCallback1) throws LiraException, IOException {
        this.referenceIncludeStore = ReferenceObfIncludeStore.loadFromFile(SystemEnvironmentConstants.USER_DIR);
        new InclusionParametersDialog(
                "Lira - Reference Obfuscation Inclusions", liraMainWindow, this.referenceIncludeStore, super.scriptEnvironment, dialogCallback1
        );
    }

    @Override
    public String getOptionsFileName() {
        return "Lira_SO.ser";
    }

    public static void accessOnReferenceInclusionsResult(ObfuscateWizardFlow obfuscateWizardFlow, Integer integer) throws LiraException, IOException {
        obfuscateWizardFlow.onReferenceInclusionsResult(integer);
    }

    @Override
    public void onOptionsResult(int ba) throws LiraException, IOException {
        if (ba == 1) {
            super.obfuscateOptions.saveToFile(SystemEnvironmentConstants.USER_DIR);
            if (super.obfuscateOptions.aj == 1) {
                ReferenceInclusionsCallback referenceInclusionsCallback = new ReferenceInclusionsCallback(this);
                this.showReferenceInclusionsDialog(super.mainWindow, referenceInclusionsCallback);
            } else {
                this.referenceIncludeStore = null;
                this.restoreMainWindow();
                LiraMainWindow liraMainWindow = super.mainWindow;
                List list1 = super.exclusionSettings.getEntryList();
                Object object = null;
                ScriptEnvironment scriptEnvironment1 = super.scriptEnvironment;
                ObfuscateOptions obfuscateOptions1 = super.obfuscateOptions;
                liraMainWindow.startObfuscation(list1, (List) null, obfuscateOptions1, scriptEnvironment1, (OperationStatusCallback) object);
            }
        } else {
            this.showNameExclusionsDialog();
        }
    }

    public ObfuscateWizardFlow(LiraMainWindow liraMainWindow, RootPackageNode rootPackageNode1, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        super(liraMainWindow, rootPackageNode1, scriptEnvironment1);
    }
}
