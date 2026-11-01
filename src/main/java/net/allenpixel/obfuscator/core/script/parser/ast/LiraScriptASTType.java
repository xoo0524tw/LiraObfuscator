package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class LiraScriptASTType extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((LiraScriptASTQualifiedType) super.parent).addNamePart(this.getValue());
    }

    public LiraScriptASTType() {
        super(218);
    }
}
