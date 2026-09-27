package net.allenpixel.core.ui;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class MainWindowCloseListener extends WindowAdapter {
    public final FacetMainWindow mainWindow;

    public MainWindowCloseListener(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.mainWindow.closeFrame();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    @Override
    public void windowClosed(WindowEvent windowEvent) {
        System.gc();
    }
}
