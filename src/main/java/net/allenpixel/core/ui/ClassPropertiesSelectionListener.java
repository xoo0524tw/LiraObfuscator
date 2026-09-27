package net.allenpixel.core.ui;

import net.allenpixel.core.ui.component.PlatformAwareJList;
import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class ClassPropertiesSelectionListener implements ActionListener, ListSelectionListener {
    public FacetMainWindow mainWindow;

    public ClassPropertiesSelectionListener(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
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
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
