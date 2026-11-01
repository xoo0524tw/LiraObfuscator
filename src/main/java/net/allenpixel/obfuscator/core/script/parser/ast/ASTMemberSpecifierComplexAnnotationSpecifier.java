package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTMemberSpecifierComplexAnnotationSpecifier extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        LiraScriptNode liraScriptNode = this.jjtGetChild(0);
        liraScriptNode.execute(this, scriptEnvironment1);
        if (super.parent instanceof ASTMemberSpecifier) {
            ((ASTMemberSpecifier) super.parent).setAnnotationSpecifier((ASTComplexAnnotationSpecifier) liraScriptNode);
        }
    }

    public ASTMemberSpecifierComplexAnnotationSpecifier() {
        super(173);
    }
}
