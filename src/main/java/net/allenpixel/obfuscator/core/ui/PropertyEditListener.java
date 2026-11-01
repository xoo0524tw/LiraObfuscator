package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.awt.event.ActionEvent;
import java.io.IOException;

public interface PropertyEditListener {
    void onEditAction(ActionEvent actionEvent) throws LiraException, IOException;

    void onEditTextChanged(String string);
}
