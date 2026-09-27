package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.proguard.ProGuardInputTranslator;
import net.allenpixel.core.util.FacetUtils;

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
            this.translatedScript = ProGuardInputTranslator.translateToFacetScript(this.translateDialog.proGuardArea.getText(), (Properties) null);
            SwingUtilities.invokeLater(this.resultUpdater);
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
