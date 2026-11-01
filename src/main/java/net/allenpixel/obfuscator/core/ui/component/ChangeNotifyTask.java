package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.util.ObservableModel;
import net.allenpixel.obfuscator.core.util.LiraUtils;

public class ChangeNotifyTask implements Runnable {
    public EdtCallbackInvoker invoker;
    public EdtCallback callback;
    public ObservableModel observableModel;
    public Object changeArg1;
    public Object changeArg2;
    public Object changeArg3;

    public ChangeNotifyTask(
            EdtCallbackInvoker edtCallbackInvoker, EdtCallback edtCallback, ObservableModel observableModel1, Object object, Object object1, Object object2
    ) {
        this.invoker = edtCallbackInvoker;
        this.callback = edtCallback;
        this.observableModel = observableModel1;
        this.changeArg1 = object;
        this.changeArg2 = object1;
        this.changeArg3 = object2;
    }

    @Override
    public void run() {
        try {
            this.invoker.invokeCallback(this.callback, this.observableModel, this.changeArg1, this.changeArg2, this.changeArg3);
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }
}
