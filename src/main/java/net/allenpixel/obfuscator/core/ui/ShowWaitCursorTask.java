package net.allenpixel.obfuscator.core.ui;

public class ShowWaitCursorTask implements Runnable {
    public final LiraMainWindow mainWindow;

    @Override
    public void run() {
        LiraMainWindow.applyWaitCursorOn(this.mainWindow);
    }

    public ShowWaitCursorTask(LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
    }
}
