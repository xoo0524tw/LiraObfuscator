package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.archive.InputFileLocation;
import net.allenpixel.obfuscator.core.archive.SourceArchive;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ObservableHolder;

import java.io.IOException;
import java.util.Set;

public class MainFrameOpenCallback extends CallbackAdapter {
    public final LiraMainWindow mainWindow;

    @Override
    public void onDialogCancelled() throws LiraException, IOException {
        this.mainWindow.setBusy(false);
        LiraMainWindow liraMainWindow = this.mainWindow;
        InputFileLocation[] inputFileLocations = (InputFileLocation[]) null;
        SourceArchive[] sourceArchives1 = (SourceArchive[]) null;
        InputFileLocation[] inputFileLocations1 = (InputFileLocation[]) null;
        InputFileLocation[] inputFileLocations2 = (InputFileLocation[]) null;
        Boolean boolean1 = LiraMainWindow.getUserPreferences(this.mainWindow).isOpenNestedArchives();
        OperationStatusCallback operationStatusCallback = (OperationStatusCallback) null;
        LiraMainWindow.invokeOpenClasses(
                liraMainWindow, inputFileLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, boolean1, (Set) null, operationStatusCallback
        );
    }

    public void onClassesOpened(
            InputFileLocation[] inputFileLocations,
            SourceArchive[] sourceArchives1,
            InputFileLocation[] inputFileLocations1,
            InputFileLocation[] inputFileLocations2,
            ObservableHolder observableHolder,
            Boolean boolean1,
            Set set1
    ) throws LiraException, IOException {
        this.mainWindow.setBusy(false);
        this.mainWindow
                .openChosenClasses(
                        inputFileLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, observableHolder, boolean1, set1, (OperationStatusCallback) null
                );
    }

    @Override
    public void onDialogResult(Object object, Object object1, Object object2, Object object3, Object object7, Object object4, Object object5, Object object6) throws LiraException, IOException {
        InputFileLocation[] inputFileLocations = (InputFileLocation[]) object;
        SourceArchive[] sourceArchives1 = (SourceArchive[]) object1;
        InputFileLocation[] inputFileLocations1 = (InputFileLocation[]) object2;
        InputFileLocation[] inputFileLocations2 = (InputFileLocation[]) object3;
        ObservableHolder observableHolder1 = (ObservableHolder) object4;
        Boolean boolean2 = (Boolean) object5;
        Set set1 = (Set) object6;
        Boolean boolean1 = boolean2;
        ObservableHolder observableHolder = observableHolder1;
        this.onClassesOpened(inputFileLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, observableHolder, boolean1, set1);
    }

    public MainFrameOpenCallback(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }
}
