package net.allenpixel.core.ui.dialog;

import net.allenpixel.GuiResources;
import net.allenpixel.UserPreferences;
import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.util.DialogCallback;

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
            JFrame jFrame, FacetClasspath facetClasspath, String string, String string1, UserPreferences userPreferences1, DialogCallback dialogCallback1
    ) {
        super(jFrame, "Obfuscated Bytecode Classpath", facetClasspath, string, "OK", string1, userPreferences1, dialogCallback1);
    }
}
