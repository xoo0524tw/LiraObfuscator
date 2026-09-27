package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;

public class TrimOptionsAction extends AbstractAction {
    public final DeleteAttributesDialog deleteAttributesDialog;

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            if (this.deleteAttributesDialog.isEnabled()) {
                this.deleteAttributesDialog.onCancel();
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public TrimOptionsAction(DeleteAttributesDialog deleteAttributesDialog1) {
        this.deleteAttributesDialog = deleteAttributesDialog1;
    }
}
