package net.allenpixel.core.ui;

import net.allenpixel.core.classfile.ProgramClass;
import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.log.MessageReporter;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.ui.dialog.MessageBoxDialog;
import net.allenpixel.core.ui.dialog.TextViewerDialog;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.FacetUtils;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Vector;

public class TrimReportViewTask implements Runnable {
    public final FacetMainWindow mainWindow;
    public final OperationStatusCallback statusCallback;
    public final MessageReporter messageReporter;
    public final TrimOptions trimOptions;
    public final Vector trimExcludeStatements;
    public final DialogCallback dialogCallback;
    public final ScriptEnvironment scriptEnvironment;

    public TrimReportViewTask(
            FacetMainWindow facetMainWindow,
            OperationStatusCallback operationStatusCallback,
            MessageReporter messageReporter1,
            TrimOptions trimOptions1,
            Vector vector,
            DialogCallback dialogCallback1,
            ScriptEnvironment scriptEnvironment1
    ) {
        this.mainWindow = facetMainWindow;
        this.statusCallback = operationStatusCallback;
        this.messageReporter = messageReporter1;
        this.trimOptions = trimOptions1;
        this.trimExcludeStatements = vector;
        this.dialogCallback = dialogCallback1;
        this.scriptEnvironment = scriptEnvironment1;
    }

    @Override
    public void run() {
        try {
            PrintWriter printWriter = null;
            FacetMainWindow facetMainWindow = null;
            Label_0093:
            {
                Label_0089:
                {
                    try {
                        printWriter = new PrintWriter(new FileWriter("Facet_TrimLog.txt"));
                    } catch (final IOException ex) {
                        if (this.statusCallback != null) {
                            this.statusCallback.setStatus(null);
                        }
                        this.messageReporter.reportError("ERROR:", "Couldn't open Facet_TrimLog.txt : " + ex.getClass().getName());
                        break Label_0089;
                    }
                    facetMainWindow = this.mainWindow;
                    break Label_0093;
                }
                facetMainWindow = this.mainWindow;
            }
            FacetMainWindow.accessClassRepository(facetMainWindow).trim(this.trimOptions, this.trimExcludeStatements, null, null, null, printWriter, this.messageReporter, this.dialogCallback, this.statusCallback, this.scriptEnvironment);
            FacetMainWindow.getSelectedItemHolder(this.mainWindow).setChangedAndNotify();
            final ProgramClass programClass = (ProgramClass) FacetMainWindow.getSelectedClassHolder(this.mainWindow).getSelectedNode();
            if (programClass != null) {
                programClass.refreshPropertyNodes();
            }
            if (printWriter != null) {
                printWriter.close();
            }
            BufferedReader bufferedReader = null;
            try {
                bufferedReader = new BufferedReader(new FileReader("Facet_TrimLog.txt"));
                bufferedReader.mark(1);
                if (bufferedReader.read() != -1) {
                    bufferedReader.reset();
                    new TextViewerDialog(this.mainWindow, "Trim report", "Trim Report (Facet_TrimLog.txt)...", bufferedReader);
                }
                try {
                    bufferedReader.close();
                } catch (final IOException ex2) {
                }
            } catch (final FileNotFoundException ex3) {
            } catch (final IOException ex4) {
                final MessageBoxDialog messageBoxDialog = new MessageBoxDialog(this.mainWindow, "Error", "Error reading Facet_TrimLog.txt : " + ex4.getClass().getName());
            } finally {
                if (bufferedReader != null) {
                    try {
                        bufferedReader.close();
                    } catch (final IOException ex5) {
                    }
                }
            }
            if (this.statusCallback != null) {
                this.statusCallback.onDialogCancelled();
            }
        } catch (final Throwable t) {
            throw FacetUtils.<RuntimeException>sneakyThrow(t);
        }
    }
}
