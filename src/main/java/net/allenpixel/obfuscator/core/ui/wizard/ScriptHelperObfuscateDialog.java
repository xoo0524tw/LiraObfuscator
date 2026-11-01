package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.core.config.ExclusionWizardSettings;
import net.allenpixel.obfuscator.core.config.ObfuscateOptions;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.util.DialogCallback;

public class ScriptHelperObfuscateDialog extends BuildHelperObfuscateOptionsDialog {
    public ScriptHelperObfuscateDialog(
            String string,
            LiraMainWindow liraMainWindow,
            ObfuscateOptions obfuscateOptions1,
            ExclusionWizardSettings exclusionWizardSettings,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1
    ) {
        super(
                "Lira Script Helper - \"obfuscate\" Statement", string, liraMainWindow, obfuscateOptions1, exclusionWizardSettings, scriptEnvironment1, dialogCallback1
        );
    }

    @Override
    public boolean openOutputChangeLog(Object object) {
        return true;
    }

    @Override
    public boolean loadInputChangeLog(Object object, Object object1) throws LiraException {
        return true;
    }
}
