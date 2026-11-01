package net.allenpixel.obfuscator.core.log;

import net.allenpixel.obfuscator.core.Engine;
import net.allenpixel.obfuscator.core.archive.InputFileLocation;
import net.allenpixel.obfuscator.core.archive.SourceArchive;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;
import net.allenpixel.obfuscator.core.util.MutableInt;
import net.allenpixel.obfuscator.core.util.NoOpCallback;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Set;

public class LoadLogWriterTask implements Runnable {
    public final Engine application;
    public final ConsoleMessageReporter messageReporter;
    public final ClassRepository classRepository;
    public final NoOpCallback callback;
    public final PrintWriter logWriter;

    @Override
    public void run() {
        try {
            DedupPrintWriter dedupPrintWriter = null;

            try {
                FileWriter fileWriter = new FileWriter("Lira_LoadLog.txt");
                dedupPrintWriter = new DedupPrintWriter(fileWriter);
            } catch (IOException iOException1) {
                this.messageReporter.reportError("ERROR:", "Couldn't open Lira_LoadLog.txt : " + iOException1.getClass().getName());
            }

            PrintWriter printWriter = null;

            try {
                printWriter = new PrintWriter(new FileWriter("Lira_WarningLog.txt"), true);
            } catch (IOException iOException) {
                this.messageReporter.reportError("ERROR:", "Couldn't open Lira_WarningLog.txt : " + iOException.getClass().getName());
            }

            ClassRepository classRepository1 = this.classRepository;
            InputFileLocation[] inputFileLocations4 = new InputFileLocation[0];
            SourceArchive[] sourceArchives1 = new SourceArchive[0];
            String string1 = (String) null;
            InputFileLocation[] inputFileLocations5 = new InputFileLocation[0];
            InputFileLocation[] inputFileLocations6 = new InputFileLocation[0];
            InputFileLocation[] inputFileLocations7 = new InputFileLocation[0];
            InputFileLocation[] inputFileLocations8 = new InputFileLocation[0];
            ConsoleMessageReporter consoleMessageReporter1 = this.messageReporter;
            NoOpCallback noOpCallback1 = this.callback;
            ScriptEnvironment scriptEnvironment2 = (ScriptEnvironment) null;
            MutableInt mutableInt1 = new MutableInt(0);
            PrintWriter printWriter2 = this.logWriter;
            MutableInt mutableInt = mutableInt1;
            PrintWriter printWriter1 = printWriter;
            DedupPrintWriter dedupPrintWriter1 = dedupPrintWriter;
            ScriptEnvironment scriptEnvironment1 = scriptEnvironment2;
            Object object5 = null;
            NoOpCallback noOpCallback = noOpCallback1;
            ConsoleMessageReporter consoleMessageReporter = consoleMessageReporter1;
            Boolean boolean1 = true;
            InputFileLocation[] inputFileLocations3 = inputFileLocations8;
            InputFileLocation[] inputFileLocations2 = inputFileLocations7;
            InputFileLocation[] inputFileLocations1 = inputFileLocations6;
            InputFileLocation[] inputFileLocations = inputFileLocations5;
            String string = string1;
            Object object4 = null;
            Object object3 = null;
            Object object2 = null;
            Object object1 = null;
            Object object = null;
            classRepository1.openClasses(
                    inputFileLocations4,
                    sourceArchives1,
                    (Set) null,
                    (Set) object,
                    (Set) object1,
                    (Set) object2,
                    (Set) object3,
                    (Set) object4,
                    string,
                    inputFileLocations,
                    inputFileLocations1,
                    inputFileLocations2,
                    inputFileLocations3,
                    boolean1,
                    consoleMessageReporter,
                    noOpCallback,
                    (OperationStatusCallback) object5,
                    scriptEnvironment1,
                    dedupPrintWriter1,
                    printWriter1,
                    mutableInt,
                    printWriter2
            );
            if (dedupPrintWriter != null) {
                dedupPrintWriter.close();
            }

            if (printWriter != null) {
                printWriter.close();
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public LoadLogWriterTask(
            Engine engine,
            ConsoleMessageReporter consoleMessageReporter,
            ClassRepository classRepository1,
            NoOpCallback noOpCallback,
            PrintWriter printWriter
    ) {
        this.application = engine;
        this.messageReporter = consoleMessageReporter;
        this.classRepository = classRepository1;
        this.callback = noOpCallback;
        this.logWriter = printWriter;
    }
}
