package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTLinkClassName extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((ASTRenameFilterParameter) object).setLinkClassName(this.getValue());
    }

    public ASTLinkClassName() {
        super(199);
    }
}
