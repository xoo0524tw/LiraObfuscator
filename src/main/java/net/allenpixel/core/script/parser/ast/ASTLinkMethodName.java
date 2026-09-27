package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTLinkMethodName extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((ASTLinkMethodSignature) object).setLinkMethodName(this.getValue());
    }

    public ASTLinkMethodName() {
        super(208);
    }
}
