package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.UserPreferences;
import net.allenpixel.obfuscator.core.classfile.hierarchy.LiraClasspath;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import javax.swing.JFrame;

public class StackTraceClasspathDialog extends ClasspathDialog {
    private static final String HELP_PAGE_ID = "038";

    @Override
    public void saveClasspathPreference(String string) {
        super.userPreferences.setBytecodeClasspath(string);
        super.userPreferences.savePreferences();
    }

    @Override
    public void showHelp() {
        GuiResources.showHelpTopic(HELP_PAGE_ID);
    }

    public StackTraceClasspathDialog(
            JFrame jFrame, LiraClasspath liraClasspath, String string, String string1, UserPreferences userPreferences1, DialogCallback dialogCallback1
    ) {
        super(jFrame, "Obfuscated Bytecode Classpath", liraClasspath, string, "OK", string1, userPreferences1, dialogCallback1);
    }
}
