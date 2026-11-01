package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTWildcardType extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((TypeTextHolder) object).setTypeText("*");
    }

    public ASTWildcardType() {
        super(221);
    }
}
