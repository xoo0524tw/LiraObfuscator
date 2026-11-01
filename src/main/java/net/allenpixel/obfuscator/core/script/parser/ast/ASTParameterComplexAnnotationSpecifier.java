package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTParameterComplexAnnotationSpecifier extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = this.jjtGetChild(0);
        liraScriptNode.execute(this, scriptEnvironment1);
        ((ASTMethodParameter) object).setAnnotationSpecifier((ASTComplexAnnotationSpecifier) liraScriptNode);
    }

    public ASTParameterComplexAnnotationSpecifier() {
        super(174);
    }
}
