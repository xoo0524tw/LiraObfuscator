package net.allenpixel.obfuscator.core.ui;

public class RestoreCursorTask implements Runnable {
    public final LiraMainWindow mainWindow;

    public RestoreCursorTask(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }

    @Override
    public void run() {
        this.mainWindow.applyDefaultCursor();
    }
}
