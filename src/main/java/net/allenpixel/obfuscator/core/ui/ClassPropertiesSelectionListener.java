package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.ui.component.PlatformAwareJList;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class ClassPropertiesSelectionListener implements ActionListener, ListSelectionListener {
    public LiraMainWindow mainWindow;

    public ClassPropertiesSelectionListener(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
    }

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        try {
            if (!listSelectionEvent.getValueIsAdjusting()) {
                PlatformAwareJList platformAwareJList = (PlatformAwareJList) listSelectionEvent.getSource();
                if (platformAwareJList.getSelectedIndex() > -1) {
                    this.mainWindow.showClassProperty(platformAwareJList.getSelectedIndex(), listSelectionEvent);
                }
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
