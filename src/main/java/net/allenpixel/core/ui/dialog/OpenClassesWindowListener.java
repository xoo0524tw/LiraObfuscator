package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class OpenClassesWindowListener extends WindowAdapter {
    public final OpenClassesDialog openClassesDialog;

    public OpenClassesWindowListener(OpenClassesDialog openClassesDialog1) {
        this.openClassesDialog = openClassesDialog1;
    }

    @Override
    public void windowClosing(WindowEvent windowEvent) {
        try {
            this.openClassesDialog.closeFrame();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
