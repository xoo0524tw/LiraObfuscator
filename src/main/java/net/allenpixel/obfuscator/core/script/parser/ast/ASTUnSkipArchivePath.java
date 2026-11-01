package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;

public class ASTUnSkipArchivePath extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        if (this.jjtGetNumChildren() == 1) {
            LiraScriptNode liraScriptNode = this.jjtGetChild(0);
            if (liraScriptNode instanceof LiraScriptASTStringLiteral) {
                LiraScriptASTStringLiteral liraScriptASTStringLiteral = (LiraScriptASTStringLiteral) liraScriptNode;
                this.value = liraScriptASTStringLiteral.getValue();
            }
        }
    }

    public ASTUnSkipArchivePath() {
        super(5);
    }
}
