package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.classfile.constpool.NumericConstantEntry;
import net.allenpixel.obfuscator.core.ui.component.ClassConstantsNode;

import javax.swing.JList;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class ConstantsListSelectionListener implements ListSelectionListener {
    public LiraMainWindow mainWindow;
    public ClassConstantsNode constantsNode;

    public ConstantsListSelectionListener(ClassConstantsNode classConstantsNode, LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
        this.constantsNode = classConstantsNode;
    }

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        if (!listSelectionEvent.getValueIsAdjusting()) {
            int selectedIndex = ((JList) listSelectionEvent.getSource()).getSelectedIndex();
            if (selectedIndex > -1) {
                NumericConstantEntry numericConstantEntry = this.constantsNode.getConstant(selectedIndex);
                this.mainWindow.showConstantEditor(numericConstantEntry, this.constantsNode.getDuplicateStrings());
            }
        }
    }
}
