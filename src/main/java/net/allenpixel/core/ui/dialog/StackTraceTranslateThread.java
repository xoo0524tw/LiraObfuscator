package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.changelog.StackTraceTranslateException;
import net.allenpixel.core.util.FacetUtils;

import javax.swing.SwingUtilities;

public class StackTraceTranslateThread extends Thread {
    public String translatedTrace;
    public final StackTraceTranslateDialog translateDialog;
    public Runnable doneRunnable;

    @Override
    public void run() {
        try {
            Runnable runnable;
            label16:
            {
                try {
                    this.translatedTrace = this.translateDialog
                            .translator
                            .translate(this.translateDialog.traceArea.getText(), this.translateDialog.useBytecodeChk.isSelected());
                } catch (StackTraceTranslateException stackTraceTranslateException) {
                    this.translatedTrace = stackTraceTranslateException.getMessage();
                    runnable = this.doneRunnable;
                    break label16;
                }

                runnable = this.doneRunnable;
            }

            SwingUtilities.invokeLater(runnable);
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public StackTraceTranslateThread(StackTraceTranslateDialog stackTraceTranslateDialog) {
        this.translateDialog = stackTraceTranslateDialog;
        this.doneRunnable = new TranslationDoneRunnable(this);
    }
}
