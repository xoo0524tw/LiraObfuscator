package net.allenpixel.core.ui.wizard;

import net.allenpixel.GuiResources;
import net.allenpixel.UserPreferences;
import net.allenpixel.core.archive.InputFileLocation;
import net.allenpixel.core.archive.SourceArchive;
import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.OperationStatusCallback;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.ClasspathDialog;
import net.allenpixel.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.core.util.ObservableHolder;

import java.io.IOException;
import java.util.Set;

public class OpenDialogHelper implements HelperDialogMarker {
    public static String helperTitle = "Open Dialog Helper";
    public boolean classesChanged;
    public InputFileLocation[] openedLocations;
    public FacetMainWindow mainWindow;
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
    ) throws FacetException, IOException {
        openDialogHelper.onClassesSelected(inputFileLocations, sourceArchives1, inputFileLocations1, inputFileLocations2, observableHolder, boolean1, set1, ba);
    }

    public OpenDialogHelper(FacetMainWindow facetMainWindow, UserPreferences userPreferences1) {
        this.mainWindow = facetMainWindow;
        this.userPreferences = userPreferences1;
        facetMainWindow.setEnabled(false);
        facetMainWindow.setBusy(true);
        this.showClasspathDialog(facetMainWindow.getClasspath());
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
    ) throws FacetException, IOException {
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
            FacetClasspath facetClasspath = this.mainWindow.getClasspath();
            if (facetClasspath == null) {
                this.showDefaultClasspathDialog();
            } else {
                this.showClasspathDialog(facetClasspath);
            }
        }
    }

    public void showDefaultClasspathDialog() {
        this.showClasspathDialog(this.mainWindow.getClasspath());
    }

    public static UserPreferences accessGetUserPreferences(OpenDialogHelper openDialogHelper) {
        return openDialogHelper.userPreferences;
    }

    public void showClasspathDialog(FacetClasspath facetClasspath) {
        OpenHelperClasspathCallback openHelperClasspathCallback = new OpenHelperClasspathCallback(this);
        new ClasspathDialog(
                this.mainWindow,
                helperTitle + " - Classpath",
                facetClasspath,
                GuiResources.getTooltipText("CLASSPATH_MSG"),
                "Next",
                GuiResources.getTooltipText("OK_PROCEED"),
                this.userPreferences,
                openHelperClasspathCallback
        );
    }
}
