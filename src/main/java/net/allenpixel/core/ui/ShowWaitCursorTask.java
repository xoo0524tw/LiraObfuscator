package net.allenpixel.core.ui;

public class ShowWaitCursorTask implements Runnable {
    public final FacetMainWindow mainWindow;

    @Override
    public void run() {
        FacetMainWindow.applyWaitCursorOn(this.mainWindow);
    }

    public ShowWaitCursorTask(FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
    }
}
