package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTParameterPlaceHolder extends FacetScriptSimpleNode {
    public ASTParameterPlaceHolder() {
        super(216);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((TypeTextHolder) object).setTypeText("?");
    }
}
