package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.proguard.ProGuardInputTranslator;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.util.Properties;
import javax.swing.SwingUtilities;

public class ProGuardTranslateThread extends Thread {
    public String translatedScript;
    public final ProGuardTranslateDialog translateDialog;
    public Runnable resultUpdater;

    public ProGuardTranslateThread(ProGuardTranslateDialog proGuardTranslateDialog) {
        this.translateDialog = proGuardTranslateDialog;
        this.resultUpdater = new ProGuardTranslateResultUpdater(this);
    }

    @Override
    public void run() {
        try {
            this.translatedScript = ProGuardInputTranslator.translateToLiraScript(this.translateDialog.proGuardArea.getText(), (Properties) null);
            SwingUtilities.invokeLater(this.resultUpdater);
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
