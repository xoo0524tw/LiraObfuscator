package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class LiraScriptASTArrayLevel extends LiraScriptSimpleNode {
    public LiraScriptASTArrayLevel() {
        super(220);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((LiraScriptASTQualifiedType) object).incrementArrayDimensions();
    }
}
