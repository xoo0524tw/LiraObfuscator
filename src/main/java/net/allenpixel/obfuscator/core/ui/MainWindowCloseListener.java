package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class MainWindowCloseListener extends WindowAdapter {
    public final LiraMainWindow mainWindow;

    public MainWindowCloseListener(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.mainWindow.closeFrame();
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    @Override
    public void windowClosed(WindowEvent windowEvent) {
        System.gc();
    }
}
