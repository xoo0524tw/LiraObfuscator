package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;

public class ASTLinkMethodSignature extends MethodSignatureNodeBase {
    public String linkMethodName;

    public void setLinkMethodName(String string) {
        this.linkMethodName = string;
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) liraScriptNode;
        aSTRenameFilterParameter.setLinkMethodSignature(this.linkMethodName);
        aSTRenameFilterParameter.setParameterAnnotations(super.parameterAnnotations);
        aSTRenameFilterParameter.setArgsPattern(super.argsPattern);
    }

    public ASTLinkMethodSignature() {
        super(207);
    }
}
