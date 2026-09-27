package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class FacetScriptASTType extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((FacetScriptASTQualifiedType) super.parent).addNamePart(this.getValue());
    }

    public FacetScriptASTType() {
        super(218);
    }
}
