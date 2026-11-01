package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTLinkMethodName extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((ASTLinkMethodSignature) object).setLinkMethodName(this.getValue());
    }

    public ASTLinkMethodName() {
        super(208);
    }
}
