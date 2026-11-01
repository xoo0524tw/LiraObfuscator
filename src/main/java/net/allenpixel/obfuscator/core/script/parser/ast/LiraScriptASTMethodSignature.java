package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;

public class LiraScriptASTMethodSignature extends MethodSpecifierChildNode {
    public LiraScriptASTMethodSignature() {
        super(206);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) liraScriptNode;
        aSTRenameFilterParameter.setMethodSpecifier(super.methodSpecifier);
        aSTRenameFilterParameter.setParameterAnnotations(super.parameterAnnotations);
        aSTRenameFilterParameter.setArgsPattern(super.argsPattern);
    }

    public void setPlusSignatureClasses() {
        ((ASTRenameFilterParameter) this.jjtGetParent()).setPlusSignatureClasses();
    }
}
