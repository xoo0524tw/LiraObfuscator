package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.util.FacetUtils;

import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;

public class EvaluationDialogEscapeAction extends AbstractAction {
    public final EvaluationLicenseDialog dialog;

    public EvaluationDialogEscapeAction(EvaluationLicenseDialog evaluationLicenseDialog) {
        this.dialog = evaluationLicenseDialog;
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            this.dialog.closeDialog();
            this.dialog.dialogCallback.onDialogCancelled();
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
