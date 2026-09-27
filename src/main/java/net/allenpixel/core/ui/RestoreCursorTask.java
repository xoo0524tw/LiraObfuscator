package net.allenpixel.core.ui;

public class RestoreCursorTask implements Runnable {
    public final FacetMainWindow mainWindow;

    public RestoreCursorTask(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }

    @Override
    public void run() {
        this.mainWindow.applyDefaultCursor();
    }
}
