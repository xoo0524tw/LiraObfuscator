package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.log.MessageReporter;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.util.DialogCallback;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.File;

public class SaveClassesTask implements Runnable {
    public final LiraMainWindow mainWindow;
    public final File saveLocation;
    public final MessageReporter messageReporter;
    public final ScriptEnvironment scriptEnvironment;
    public final DialogCallback progressCallback;
    public final DialogCallback completionCallback;

    @Override
    public void run() {
        try {
            LiraMainWindow.accessClassRepository(this.mainWindow)
                    .saveAll(1, false, false, (String) null, this.saveLocation, this.messageReporter, this.scriptEnvironment, this.progressCallback);
            if (this.completionCallback != null) {
                this.completionCallback.onDialogCancelled();
            }
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public SaveClassesTask(
            LiraMainWindow liraMainWindow,
            File file1,
            MessageReporter messageReporter1,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1,
            DialogCallback dialogCallback2
    ) {
        this.mainWindow = liraMainWindow;
        this.saveLocation = file1;
        this.messageReporter = messageReporter1;
        this.scriptEnvironment = scriptEnvironment1;
        this.progressCallback = dialogCallback1;
        this.completionCallback = dialogCallback2;
    }
}
