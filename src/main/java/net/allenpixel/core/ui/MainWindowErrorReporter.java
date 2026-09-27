package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.dialog.EscapeClosableFrame;

import java.io.IOException;

public class MainWindowErrorReporter extends GuiMessageReporter {
    public final FacetMainWindow mainWindow;

    @Override
    public void reportErrorWithDetail(Object object, String string, String string1) throws FacetException, IOException {
        String string2 = (String) object;
        super.reportErrorWithDetail(string2, string, string1);
        String string3 = string2 + this.getSeparatorFor(string2) + string;
        FacetMainWindow.getLogWriter(this.mainWindow).println(string3);
        FacetMainWindow.getLogWriter(this.mainWindow).println(string1);
        FacetMainWindow.getLogWriter(this.mainWindow).flush();
        this.mainWindow.closeFrame();
    }

    public MainWindowErrorReporter(FacetMainWindow facetMainWindow, EscapeClosableFrame escapeClosableFrame, ScriptEnvironment scriptEnvironment1) {
        super(escapeClosableFrame, scriptEnvironment1);
        this.mainWindow = facetMainWindow;
    }

    @Override
    public void reportError(Object object, String string) throws FacetException, IOException {
        String string1 = (String) object;
        super.reportError(string1, string);
        String string2 = string1 + this.getSeparatorFor(string1) + string;
        FacetMainWindow.getLogWriter(this.mainWindow).println(string2);
        FacetMainWindow.getLogWriter(this.mainWindow).flush();
        this.mainWindow.closeFrame();
    }
}
