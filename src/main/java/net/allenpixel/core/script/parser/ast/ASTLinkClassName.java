package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTLinkClassName extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((ASTRenameFilterParameter) object).setLinkClassName(this.getValue());
    }

    public ASTLinkClassName() {
        super(199);
    }
}
