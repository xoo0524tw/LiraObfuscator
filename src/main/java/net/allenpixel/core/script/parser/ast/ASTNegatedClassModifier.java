package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTNegatedClassModifier extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((ASTRenameFilterParameter) object).addClassModifier("!" + this.value);
    }

    public ASTNegatedClassModifier() {
        super(141);
    }
}
