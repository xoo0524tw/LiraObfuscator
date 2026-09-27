package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTWildcardType extends FacetScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((TypeTextHolder) object).setTypeText("*");
    }

    public ASTWildcardType() {
        super(221);
    }
}
