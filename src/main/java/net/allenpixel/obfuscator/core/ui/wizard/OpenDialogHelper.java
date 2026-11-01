package net.allenpixel.obfuscator.core.ui.wizard;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.UserPreferences;
import net.allenpixel.obfuscator.core.archive.InputFileLocation;
import net.allenpixel.obfuscator.core.archive.SourceArchive;
import net.allenpixel.obfuscator.core.classfile.hierarchy.LiraClasspath;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.ui.OperationStatusCallback;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.dialog.ClasspathDialog;
import net.allenpixel.obfuscator.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.obfuscator.core.util.ObservableHolder;

import java.io.IOException;
import java.util.Set;

public class OpenDialogHelper implements HelperDialogMarker {
    public static String helperTitle = "Open Dialog Helper";
    public boolean classesChanged;
    public InputFileLocation[] openedLocations;
    public LiraMainWindow mainWindow;
    public UserPreferences userPreferences;

    public void finishHelper() {
        this.mainWindow.setEnabled(true);
        this.mainWindow.toFront();
        this.mainWindow.setBusy(false);
    }

    public static void accessOnClasspathResult(OpenDialogHelper openDialogHelper, Integer integer) {
        openDialogHelper.onClasspathResult(integer);
    }

    public void showOpenClassesDialog() {
        OpenClassesDialogCallback openClassesDialogCallback = new OpenClassesDialogCallback(this);
        this.mainWindow.setEnabled(false);
        new WizardOpenClassesDialog(
                this.mainWindow,
                helperTitle + " - Open Classes",
                "OK",
                true,
                this.userPreferences.getOpenClassesDirectory(),
                this.userPreferences.isOpenNestedArchives(),
                null,
                openClassesDialogCallback
        );
    }

    public void showInitialOpenClassesDialog() {
        this.showOpenClassesDialog();
    }

    public static void accessOnClassesSelected(
            OpenDialogHelper openDialogHelper,
            InputFileLocation[] inputFileLocations,
            SourceArchive[] sourceArchives1,
            InputFileLocation[] inputFileLocations1,
            InputFileLocation[] inputFileLocations2,
            ObservableHolder observableHolder,
            Boolean boolean1,
            Set set1,
            int ba
    ) throws LiraException, IOException {
        openDialogHelper.onClassesSelected(inputFileLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, observableHolder, boolean1, set1, ba);
    }

    public OpenDialogHelper(LiraMainWindow liraMainWindow, UserPreferences userPreferences1) {
        this.mainWindow = liraMainWindow;
        this.userPreferences = userPreferences1;
        liraMainWindow.setEnabled(false);
        liraMainWindow.setBusy(true);
        this.showClasspathDialog(liraMainWindow.getClasspath());
    }

    public void onClasspathResult(int ba) {
        if (ba == 1) {
            if (this.openedLocations == null) {
                this.showInitialOpenClassesDialog();
            } else {
                this.showOpenClassesDialog();
            }
        }
    }

    public void onClassesSelected(
            InputFileLocation[] inputFileLocations,
            SourceArchive[] sourceArchives1,
            InputFileLocation[] inputFileLocations1,
            InputFileLocation[] inputFileLocations2,
            ObservableHolder observableHolder,
            Boolean boolean1,
            Set set1,
            int ba
    ) throws LiraException, IOException {
        if (inputFileLocations != null) {
            this.openedLocations = inputFileLocations;
            this.classesChanged = true;
        }

        String string = (String) observableHolder.getValue();
        if (string != null) {
            this.userPreferences.setOpenClassesDirectory(string);
        }

        if (ba == 1) {
            this.mainWindow
                    .openChosenClasses(
                            this.openedLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, observableHolder, boolean1, set1, (OperationStatusCallback) null
                    );
        } else {
            LiraClasspath liraClasspath = this.mainWindow.getClasspath();
            if (liraClasspath == null) {
                this.showDefaultClasspathDialog();
            } else {
                this.showClasspathDialog(liraClasspath);
            }
        }
    }

    public void showDefaultClasspathDialog() {
        this.showClasspathDialog(this.mainWindow.getClasspath());
    }

    public static UserPreferences accessGetUserPreferences(OpenDialogHelper openDialogHelper) {
        return openDialogHelper.userPreferences;
    }

    public void showClasspathDialog(LiraClasspath liraClasspath) {
        OpenHelperClasspathCallback openHelperClasspathCallback = new OpenHelperClasspathCallback(this);
        new ClasspathDialog(
                this.mainWindow,
                helperTitle + " - Classpath",
                liraClasspath,
                GuiResources.getTooltipText("CLASSPATH_MSG"),
                "Next",
                GuiResources.getTooltipText("OK_PROCEED"),
                this.userPreferences,
                openHelperClasspathCallback
        );
    }
}
