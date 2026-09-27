package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTPlusSignatureClasses extends FacetScriptSimpleNode {
    public ASTPlusSignatureClasses() {
        super(156);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((FacetScriptASTMethodSignature) object).setPlusSignatureClasses();
    }
}
