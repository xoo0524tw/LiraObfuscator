package net.allenpixel.core.ui;

import net.allenpixel.core.exceptions.FacetException;

import java.awt.event.ActionEvent;
import java.io.IOException;

public interface PropertyEditListener {
    void onEditAction(ActionEvent actionEvent) throws FacetException, IOException;

    void onEditTextChanged(String string);
}
