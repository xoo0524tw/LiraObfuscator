package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class LiraScriptASTClassModifier extends ScriptValueNode {
    public LiraScriptASTClassModifier() {
        super(140);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((ASTRenameFilterParameter) object).addClassModifier(this.value);
    }
}
