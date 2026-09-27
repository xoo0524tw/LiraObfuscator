package net.allenpixel.core.ui;

import net.allenpixel.core.ui.component.PlatformAwareJList;
import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class BrowserClassListListener implements ActionListener, ListSelectionListener {
    public FacetMainWindow mainWindow;

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
    }

    public BrowserClassListListener(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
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
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
