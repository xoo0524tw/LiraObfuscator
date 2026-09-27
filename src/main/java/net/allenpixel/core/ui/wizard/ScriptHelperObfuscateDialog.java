package net.allenpixel.core.ui.wizard;

import net.allenpixel.core.config.ExclusionWizardSettings;
import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.util.DialogCallback;

public class ScriptHelperObfuscateDialog extends BuildHelperObfuscateOptionsDialog {
    public ScriptHelperObfuscateDialog(
            String string,
            FacetMainWindow facetMainWindow,
            ObfuscateOptions obfuscateOptions1,
            ExclusionWizardSettings exclusionWizardSettings,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1
    ) {
        super(
                "Facet Script Helper - \"obfuscate\" Statement", string, facetMainWindow, obfuscateOptions1, exclusionWizardSettings, scriptEnvironment1, dialogCallback1
        );
    }

    @Override
    public boolean openOutputChangeLog(Object object) {
        return true;
    }

    @Override
    public boolean loadInputChangeLog(Object object, Object object1) throws FacetException {
        return true;
    }
}
