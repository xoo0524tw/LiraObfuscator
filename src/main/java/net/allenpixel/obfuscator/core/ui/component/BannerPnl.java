package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.ProductInfo;
import net.allenpixel.obfuscator.core.Engine;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;

/** Product information shared by the startup and About dialogs. */
public class BannerPnl extends BevelBorderPanel {
    public static final Color FALLBACK_BACKGROUND = new Color(198, 198, 198);

    public BannerPnl(Engine engine) throws LiraException, IOException {
        super(false);
        this.setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        this.setBorder(BorderFactory.createEmptyBorder(16, 28, 16, 28));
        JLabel title = new JLabel(ProductInfo.NAME);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
        this.addCentered(title);
        this.add(Box.createVerticalStrut(8));
        this.addCentered(new JLabel("Version " + ProductInfo.VERSION));
        this.add(Box.createVerticalStrut(8));
        this.addCentered(new JLabel("Copyright 2026 AllenPixel"));
        this.addCentered(new JLabel(ProductInfo.WEBSITE));
    }

    private void addCentered(JLabel label) {
        label.setAlignmentX(0.5f);
        this.add(label);
    }
}
