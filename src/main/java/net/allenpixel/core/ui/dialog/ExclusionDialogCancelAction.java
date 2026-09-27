package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;

public class ExclusionDialogCancelAction extends AbstractAction {
    public final ParameterListDialog dialog;

    public ExclusionDialogCancelAction(ParameterListDialog parameterListDialog1) {
        this.dialog = parameterListDialog1;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            if (this.isEnabled()) {
                this.dialog.cancelDialog();
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
