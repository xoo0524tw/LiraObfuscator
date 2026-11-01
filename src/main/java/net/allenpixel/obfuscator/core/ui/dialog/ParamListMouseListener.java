package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.ui.component.DisableableListItem;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

public class ParamListMouseListener extends MouseAdapter {
    public final ParameterListDialog parameterListDialog;

    public ParamListMouseListener(ParameterListDialog parameterListDialog1) {
        this.parameterListDialog = parameterListDialog1;
    }

    @Override
    public void mouseClicked(MouseEvent mouseEvent) {
        try {
            if (mouseEvent.getClickCount() == 2) {
                int ba = this.parameterListDialog.paramList.locationToIndex(mouseEvent.getPoint());
                if (ba > -1 && !((DisableableListItem) this.parameterListDialog.paramListModel.getElementAt(ba)).isDisabled()) {
                    this.parameterListDialog.modifySelectedParameter();
                }
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
