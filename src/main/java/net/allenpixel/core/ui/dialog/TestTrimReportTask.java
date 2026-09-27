package net.allenpixel.core.ui.dialog;

import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.exceptions.ClassLoadFailureException;
import net.allenpixel.core.exceptions.FacetProcessingException;
import net.allenpixel.core.log.MessageReporter;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.FacetUtils;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.util.Vector;

public class TestTrimReportTask implements Runnable {
    public final TrimExclusionsBaseDialog trimDialog;
    public final Vector trimExcludeParams;
    public final MessageReporter messageReporter;
    public final DialogCallback callback;

    @Override
    public void run() {
        try {
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            PrintWriter printWriter = new PrintWriter(byteArrayOutputStream);

            try {
                ScriptEnvironment scriptEnvironment1 = this.trimDialog.scriptEnvironment;
                TrimOptions trimOptions1 = this.trimDialog.trimOptions;
                DialogCallback dialogCallback1 = this.callback;
                PrintWriter printWriter1 = printWriter;
                this.trimDialog
                        .classRepository
                        .reportTrimPreview(this.trimExcludeParams, (Vector) null, printWriter1, dialogCallback1, trimOptions1, scriptEnvironment1);
                printWriter.close();
                String string = byteArrayOutputStream.toString();
                if (string.length() > -1) {
                    new TextViewerDialog(this.trimDialog, "Test trim report", "Test Trim Report...", string, false, true, false);
                }
            } catch (ClassLoadFailureException classLoadFailureException) {
                this.messageReporter.reportError("FILE ERROR:", classLoadFailureException.getMessage());
            } catch (FacetProcessingException facetProcessingException) {
                this.messageReporter.reportError("ERROR:", facetProcessingException.getMessage());
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public TestTrimReportTask(TrimExclusionsBaseDialog trimExclusionsBaseDialog, Vector vector, MessageReporter messageReporter1, DialogCallback dialogCallback1) {
        this.trimDialog = trimExclusionsBaseDialog;
        this.trimExcludeParams = vector;
        this.messageReporter = messageReporter1;
        this.callback = dialogCallback1;
    }
}
