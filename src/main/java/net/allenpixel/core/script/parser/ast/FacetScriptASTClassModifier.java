package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class FacetScriptASTClassModifier extends ScriptValueNode {
    public FacetScriptASTClassModifier() {
        super(140);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((ASTRenameFilterParameter) object).addClassModifier(this.value);
    }
}
