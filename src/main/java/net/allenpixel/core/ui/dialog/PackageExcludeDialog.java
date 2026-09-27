package net.allenpixel.core.ui.dialog;

import net.allenpixel.GuiResources;
import net.allenpixel.core.ui.component.RenameFilterModel;
import net.allenpixel.core.util.DialogCallback;

import javax.swing.JFrame;

public class PackageExcludeDialog extends ExcludeParameterDialogBase {
    public PackageNameParamPanel packagePanel;

    public PackageExcludeDialog(JFrame jFrame, RenameFilterModel renameFilterModel, DialogCallback dialogCallback1) {
        super(jFrame, "Facet Package Exclude Parameter", renameFilterModel, 1, dialogCallback1);
    }

    @Override
    public final void showHelp() {
        GuiResources.showHelpTopic("027");
    }

    @Override
    public void buildTabs() {
        this.packagePanel = new PackageNameParamPanel(this, super.filterModel, false, super.exclusionType);
        super.tabbedPane.addTab("Package", this.packagePanel);
    }
}
