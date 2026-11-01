package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ObservableModel;

import java.io.IOException;
import javax.swing.SwingUtilities;

public class EdtCallbackInvoker {
    public EdtCallbackInvoker(EdtCallback edtCallback, ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException {
        if (SwingUtilities.isEventDispatchThread()) {
            this.invokeCallback(edtCallback, observableModel1, object, object1, object2);
        } else {
            SwingUtilities.invokeLater(new ChangeNotifyTask(this, edtCallback, observableModel1, object, object1, object2));
        }
    }

    public final void invokeCallback(EdtCallback edtCallback, ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException {
        edtCallback.handleChangeOnEdt(observableModel1, object, object1, object2);
    }
}
