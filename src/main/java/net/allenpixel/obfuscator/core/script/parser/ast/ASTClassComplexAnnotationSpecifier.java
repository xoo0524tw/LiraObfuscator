package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTClassComplexAnnotationSpecifier extends LiraScriptSimpleNode {
    public ASTClassComplexAnnotationSpecifier() {
        super(171);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        LiraScriptNode liraScriptNode1 = this.jjtGetChild(0);
        liraScriptNode1.execute(this, scriptEnvironment1);
        if (super.parent instanceof ASTRenameFilterParameter) {
            ((ASTRenameFilterParameter) liraScriptNode).setClassAnnotation((ASTComplexAnnotationSpecifier) liraScriptNode1);
        }
    }
}
