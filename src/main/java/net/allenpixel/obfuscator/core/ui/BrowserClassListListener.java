package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.ui.component.PlatformAwareJList;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class BrowserClassListListener implements ActionListener, ListSelectionListener {
    public LiraMainWindow mainWindow;

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
    }

    public BrowserClassListListener(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        try {
            PlatformAwareJList platformAwareJList = (PlatformAwareJList) listSelectionEvent.getSource();
            if (!listSelectionEvent.getValueIsAdjusting()) {
                int selectedIndex = platformAwareJList.getSelectedIndex();
                if (selectedIndex > -1) {
                    this.mainWindow.selectClass(selectedIndex);
                }
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
