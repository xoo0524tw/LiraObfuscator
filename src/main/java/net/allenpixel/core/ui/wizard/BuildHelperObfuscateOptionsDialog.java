package net.allenpixel.core.ui.wizard;

import net.allenpixel.GuiResources;
import net.allenpixel.core.config.ExclusionWizardSettings;
import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.ObfuscateOptionsDialog;
import net.allenpixel.core.util.DialogCallback;

import javax.swing.JButton;

public class BuildHelperObfuscateOptionsDialog extends ObfuscateOptionsDialog {
    public BuildHelperObfuscateOptionsDialog(
            String string,
            String string1,
            FacetMainWindow facetMainWindow,
            ObfuscateOptions obfuscateOptions1,
            ExclusionWizardSettings exclusionWizardSettings,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1
    ) {
        super(string, string1, facetMainWindow, obfuscateOptions1, exclusionWizardSettings, scriptEnvironment1, dialogCallback1);
    }

    @Override
    public void createButtons(String string) {
        super.previousBtn = new JButton("Previous");
        super.previousBtn.setToolTipText(GuiResources.getTooltipText("PREVIOUS_SCREEN"));
        super.okBtn = new JButton("Next");
        super.okBtn.setToolTipText(string);
        super.cancelBtn = new JButton("Cancel");
        super.cancelBtn.setToolTipText(GuiResources.getTooltipText("CANCEL_DIALOG"));
        super.helpBtn = new JButton("Help");
        super.helpBtn.setToolTipText(GuiResources.getTooltipText("SCREEN_HELP"));
    }
}
