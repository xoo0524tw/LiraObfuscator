package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.dialog.EscapeClosableFrame;

import java.io.IOException;

public class MainWindowErrorReporter extends GuiMessageReporter {
    public final LiraMainWindow mainWindow;

    @Override
    public void reportErrorWithDetail(Object object, String string, String string1) throws LiraException, IOException {
        String string2 = (String) object;
        super.reportErrorWithDetail(string2, string, string1);
        String string3 = string2 + this.getSeparatorFor(string2) + string;
        LiraMainWindow.getLogWriter(this.mainWindow).println(string3);
        LiraMainWindow.getLogWriter(this.mainWindow).println(string1);
        LiraMainWindow.getLogWriter(this.mainWindow).flush();
        this.mainWindow.closeFrame();
    }

    public MainWindowErrorReporter(LiraMainWindow liraMainWindow, EscapeClosableFrame escapeClosableFrame, ScriptEnvironment scriptEnvironment1) {
        super(escapeClosableFrame, scriptEnvironment1);
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void reportError(Object object, String string) throws LiraException, IOException {
        String string1 = (String) object;
        super.reportError(string1, string);
        String string2 = string1 + this.getSeparatorFor(string1) + string;
        LiraMainWindow.getLogWriter(this.mainWindow).println(string2);
        LiraMainWindow.getLogWriter(this.mainWindow).flush();
        this.mainWindow.closeFrame();
    }
}
