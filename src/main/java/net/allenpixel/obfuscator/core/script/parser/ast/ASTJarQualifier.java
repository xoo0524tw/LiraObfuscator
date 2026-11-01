package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTJarQualifier extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        this.jjtGetNumChildren();
        String string = ((LiraScriptASTStringLiteral) this.jjtGetChild(0)).getValue();
        ((ASTRenameFilterParameter) object).setArchivePathPattern(string);
    }

    public ASTJarQualifier() {
        super(188);
    }
}
