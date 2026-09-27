package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;

public class DialogEscapeAction extends AbstractAction {
    public final OwnedFrameDialogBase dialog;

    public DialogEscapeAction(OwnedFrameDialogBase ownedFrameDialogBase) {
        this.dialog = ownedFrameDialogBase;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            if (this.dialog.isEnabled()) {
                this.dialog.cancelDialog();
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
