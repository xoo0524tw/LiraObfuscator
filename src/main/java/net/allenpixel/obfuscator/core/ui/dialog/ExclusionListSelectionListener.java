package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.ui.component.DisableableListItem;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class ExclusionListSelectionListener implements ListSelectionListener {
    public final ParameterListDialog dialog;

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        try {
            if (!this.dialog.removingItem) {
                if (this.dialog.paramList.getSelectedIndex() > -1) {
                    DisableableListItem disableableListItem = (DisableableListItem) this.dialog.paramList.getSelectedValue();
                    if (!disableableListItem.isDisabled()) {
                        this.dialog.mainModifyBtn.setEnabled(true);
                        this.dialog.mainDeleteBtn.setEnabled(true);
                    } else {
                        this.dialog.mainModifyBtn.setEnabled(false);
                        this.dialog.mainDeleteBtn.setEnabled(false);
                    }

                    String string = (String) disableableListItem.getItem();
                    String string1 = this.dialog.parseParameter(string).buildDescription(this.dialog.paramKind);
                    this.dialog.explanationArea.setText(string1);
                    this.dialog.explanationArea.setCaretPosition(0);
                }
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public ExclusionListSelectionListener(ParameterListDialog parameterListDialog1) {
        this.dialog = parameterListDialog1;
    }
}
