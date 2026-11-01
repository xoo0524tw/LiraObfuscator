package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.obfuscator.core.config.TrimExcludeSettings;
import net.allenpixel.obfuscator.core.config.TrimOptions;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.component.ConstraintLayout;
import net.allenpixel.obfuscator.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.obfuscator.core.ui.dialog.TrimExclusionsDialogBase;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.awt.Container;
import java.io.IOException;
import java.util.Vector;
import javax.swing.JButton;

public class TrimExcludeHelperDialog extends TrimExclusionsDialogBase implements HelperDialogMarker {
    public JButton previousBtn;
    public static String[] layoutConstraints = new String[]{
            "layout.minWidth=btnWidth*5+30",
            "layout.minHeight=250",
            "mainPnl.left=5",
            "mainPnl.top=5",
            "mainPnl.right=container.right-5",
            "mainPnl.bottom=container.bottom-btnHeight-extraPnl.defaultHeight-20",
            "extraPnl.left=5",
            "extraPnl.top=mainPnl.bottom+10",
            "extraPnl.right=container.right-5",
            "btnWidth=max(previousBtn.defaultWidth, okBtn.defaultWidth, skipBtn.defaultWidth, cancelBtn.defaultWidth, helpBtn.defaultWidth)",
            "btnHeight=max(previousBtn.defaultHeight, okBtn.defaultHeight, skipBtn.defaultHeight, cancelBtn.defaultHeight, helpBtn.defaultHeight)",
            "previousBtn.top=extraPnl.bottom+5",
            "previousBtn.centerX=container.width*10/100",
            "previousBtn.width=btnWidth",
            "previousBtn.height=btnHeight",
            "okBtn.top=previousBtn.top",
            "okBtn.centerX=container.width*30/100",
            "okBtn.width=btnWidth",
            "okBtn.height=btnHeight",
            "skipBtn.top=previousBtn.top",
            "skipBtn.centerX=container.width*50/100",
            "skipBtn.width=btnWidth",
            "skipBtn.height=btnHeight",
            "cancelBtn.top=previousBtn.top",
            "cancelBtn.centerX=container.width*70/100",
            "cancelBtn.width=btnWidth",
            "cancelBtn.height=btnHeight",
            "helpBtn.top=previousBtn.top",
            "helpBtn.centerX=container.width*90/100",
            "helpBtn.width=btnWidth",
            "helpBtn.height=btnHeight"
    };
    public JButton skipBtn;

    @Override
    public void layoutButtons(ConstraintLayout constraintLayout1, Container container1) {
        this.previousBtn = new JButton("Previous");
        this.previousBtn.setToolTipText(GuiResources.getTooltipText("PREVIOUS_SCREEN"));
        super.okBtn = new JButton("Next");
        super.okBtn.setToolTipText(GuiResources.getTooltipText("OK_TRIM_EXCLUDE"));
        this.skipBtn = new JButton("Skip");
        this.skipBtn.setToolTipText(GuiResources.getTooltipText("SKIP_TO_NEXT"));
        super.cancelBtn = new JButton("Cancel");
        super.cancelBtn.setToolTipText(GuiResources.getTooltipText("CANCEL_DIALOG"));
        super.helpBtn = new JButton("Help");
        super.helpBtn.setToolTipText(GuiResources.getTooltipText("SCREEN_HELP"));
        TrimExcludeHelperButtonListener trimExcludeHelperButtonListener = new TrimExcludeHelperButtonListener(this);
        this.previousBtn.addActionListener(trimExcludeHelperButtonListener);
        super.okBtn.addActionListener(trimExcludeHelperButtonListener);
        this.skipBtn.addActionListener(trimExcludeHelperButtonListener);
        super.cancelBtn.addActionListener(trimExcludeHelperButtonListener);
        super.helpBtn.addActionListener(trimExcludeHelperButtonListener);
        ScriptTrimExcludeKeyListener scriptTrimExcludeKeyListener = new ScriptTrimExcludeKeyListener(this);
        this.previousBtn.addKeyListener(scriptTrimExcludeKeyListener);
        super.okBtn.addKeyListener(scriptTrimExcludeKeyListener);
        this.skipBtn.addKeyListener(scriptTrimExcludeKeyListener);
        super.cancelBtn.addKeyListener(scriptTrimExcludeKeyListener);
        super.helpBtn.addKeyListener(scriptTrimExcludeKeyListener);
        container1.add(this.previousBtn, "previousBtn");
        container1.add(super.okBtn, "okBtn");
        container1.add(this.skipBtn, "skipBtn");
        container1.add(super.cancelBtn, "cancelBtn");
        container1.add(super.helpBtn, "helpBtn");
        constraintLayout1.setConstraints(layoutConstraints);
    }

    public void goToPreviousStep() throws LiraException, IOException {
        super.closedByButton = true;
        this.closeFrame();
        this.saveParameters();
        super.callback.onDialogResult(2);
    }

    public void skipStep() throws LiraException, IOException {
        super.closedByButton = true;
        this.closeFrame();
        super.callback.onDialogResult(4);
    }

    public TrimExcludeHelperDialog(
            LiraMainWindow liraMainWindow,
            Vector vector,
            TrimExcludeSettings trimExcludeSettings1,
            ClassRepository classRepository1,
            TrimOptions trimOptions1,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1
    ) throws LiraException, IOException {
        super(
                "Lira Script Helper - \"trimExclude\" Statement",
                liraMainWindow,
                vector,
                trimExcludeSettings1,
                classRepository1,
                trimOptions1,
                scriptEnvironment1,
                dialogCallback1
        );
    }
}
