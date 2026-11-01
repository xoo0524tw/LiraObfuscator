package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

public class MainMenuActionForwarder implements ActionListener {
    public final LiraMainWindow mainWindow;

    public MainMenuActionForwarder(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            this.mainWindow.handleMenuAction(actionEvent);
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
