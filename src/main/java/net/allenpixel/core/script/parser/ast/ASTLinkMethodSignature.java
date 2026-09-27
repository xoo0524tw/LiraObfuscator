package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;

import java.io.IOException;

public class ASTLinkMethodSignature extends MethodSignatureNodeBase {
    public String linkMethodName;

    public void setLinkMethodName(String string) {
        this.linkMethodName = string;
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) facetScriptNode;
        aSTRenameFilterParameter.setLinkMethodSignature(this.linkMethodName);
        aSTRenameFilterParameter.setParameterAnnotations(super.parameterAnnotations);
        aSTRenameFilterParameter.setArgsPattern(super.argsPattern);
    }

    public ASTLinkMethodSignature() {
        super(207);
    }
}
