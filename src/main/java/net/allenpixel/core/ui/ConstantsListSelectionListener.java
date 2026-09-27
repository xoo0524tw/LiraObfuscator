package net.allenpixel.core.ui;

import net.allenpixel.core.classfile.constpool.NumericConstantEntry;
import net.allenpixel.core.ui.component.ClassConstantsNode;

import javax.swing.JList;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class ConstantsListSelectionListener implements ListSelectionListener {
    public FacetMainWindow mainWindow;
    public ClassConstantsNode constantsNode;

    public ConstantsListSelectionListener(ClassConstantsNode classConstantsNode, FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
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
