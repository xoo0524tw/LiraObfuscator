package net.allenpixel.core.ui;

import net.allenpixel.core.log.MessageReporter;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.util.DialogCallback;
import net.allenpixel.core.util.FacetUtils;

import java.io.File;

public class SaveClassesTask implements Runnable {
    public final FacetMainWindow mainWindow;
    public final File saveLocation;
    public final MessageReporter messageReporter;
    public final ScriptEnvironment scriptEnvironment;
    public final DialogCallback progressCallback;
    public final DialogCallback completionCallback;

    @Override
    public void run() {
        try {
            FacetMainWindow.accessClassRepository(this.mainWindow)
                    .saveAll(1, false, false, (String) null, this.saveLocation, this.messageReporter, this.scriptEnvironment, this.progressCallback);
            if (this.completionCallback != null) {
                this.completionCallback.onDialogCancelled();
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public SaveClassesTask(
            FacetMainWindow facetMainWindow,
            File file1,
            MessageReporter messageReporter1,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1,
            DialogCallback dialogCallback2
    ) {
        this.mainWindow = facetMainWindow;
        this.saveLocation = file1;
        this.messageReporter = messageReporter1;
        this.scriptEnvironment = scriptEnvironment1;
        this.progressCallback = dialogCallback1;
        this.completionCallback = dialogCallback2;
    }
}
