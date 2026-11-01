package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.ui.component.AbstractDocumentListener;

public class PropertyEditFieldListener extends AbstractDocumentListener {
    public final ConstantPoolEntryEditPanel editPanel;

    @Override
    public void onDocumentChanged(Object object) {
        this.editPanel.onEditTextChanged(this.editPanel.propertyEditFld.getText());
    }

    public PropertyEditFieldListener(ConstantPoolEntryEditPanel constantPoolEntryEditPanel) {
        this.editPanel = constantPoolEntryEditPanel;
    }
}
