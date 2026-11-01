package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;

public class ASTBasicMethodSignature extends MethodSpecifierChildNode {
    public ASTBasicMethodSignature() {
        super(205);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTMemberSpecifier aSTMemberSpecifier = (ASTMemberSpecifier) liraScriptNode;
        aSTMemberSpecifier.setMethodSpecifier(super.methodSpecifier);
        aSTMemberSpecifier.setParameterAnnotations(super.parameterAnnotations);
        aSTMemberSpecifier.setMethodArgsPattern(super.argsPattern);
    }
}
