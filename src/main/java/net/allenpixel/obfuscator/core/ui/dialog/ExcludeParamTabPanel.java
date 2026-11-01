package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.ui.component.RenameFilterModel;
import net.allenpixel.obfuscator.core.util.ParamEditorMarker;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

public abstract class ExcludeParamTabPanel extends JPanel implements ParamEditorMarker {
    public JLabel hintLabel;
    public JTextField nameField;
    public int exclusionType;
    public JFrame ownerFrame;
    public RenameFilterModel filterModel;

    public ExcludeParamTabPanel(JFrame jFrame, RenameFilterModel renameFilterModel, int exclusionType) {
        this.exclusionType = exclusionType;
        this.ownerFrame = jFrame;
        this.filterModel = renameFilterModel;
    }

    public abstract void buildPanel();
}
