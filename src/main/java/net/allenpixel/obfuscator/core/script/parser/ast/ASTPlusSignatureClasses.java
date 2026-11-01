package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTPlusSignatureClasses extends LiraScriptSimpleNode {
    public ASTPlusSignatureClasses() {
        super(156);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((LiraScriptASTMethodSignature) object).setPlusSignatureClasses();
    }
}
