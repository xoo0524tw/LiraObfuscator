package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.Engine;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.component.BannerPnl;
import net.allenpixel.obfuscator.core.ui.component.ConstraintLayout;
import net.allenpixel.obfuscator.core.ui.component.SwingUtils;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.IOException;
import javax.swing.JButton;
import javax.swing.JFrame;

public class AboutDialog extends EscapeClosingDialogBase implements ActionListener {
    public JButton okBtn;
    public static String[] layoutSpec = new String[]{
            "bannerPnl.top=0", "bannerPnl.left=0", "okBtn.centerX=container.width*50/100", "okBtn.top=bannerPnl.bottom+10", "container.defaultBottomPad=10"
    };
    public BannerPnl bannerPnl;

    public AboutDialog(JFrame jFrame, String string, Engine engine) throws LiraException, IOException {
        super(jFrame, string, true);
        this.buildLayout(engine);
        this.showCenteredOnOwner();
    }

    @Override
    public void actionPerformed(ActionEvent actionEvent) {
        try {
            this.closeDialog();
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public void buildLayout(Engine engine) throws LiraException, IOException {
        Container container1 = this.getContentPane();
        ConstraintLayout constraintLayout1 = new ConstraintLayout(container1);
        container1.setLayout(constraintLayout1);
        this.bannerPnl = new BannerPnl(engine);
        container1.add(this.bannerPnl, "bannerPnl");
        this.okBtn = new JButton("OK");
        this.okBtn.addActionListener(this);
        container1.add(this.okBtn, "okBtn");
        constraintLayout1.setConstraints(layoutSpec);
        SwingUtils.packOnEdt(this);
        this.setResizable(false);
        AboutDialogEnterKeyListener aboutDialogEnterKeyListener = new AboutDialogEnterKeyListener(this);
        this.okBtn.addKeyListener(aboutDialogEnterKeyListener);
    }
}
