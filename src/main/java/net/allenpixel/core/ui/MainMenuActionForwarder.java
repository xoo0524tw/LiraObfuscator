package net.allenpixel.core.ui;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

public class MainMenuActionForwarder implements ActionListener {
    public final FacetMainWindow mainWindow;

    public MainMenuActionForwarder(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            this.mainWindow.handleMenuAction(actionEvent);
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
