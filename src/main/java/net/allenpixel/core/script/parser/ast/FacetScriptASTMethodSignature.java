package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;

import java.io.IOException;

public class FacetScriptASTMethodSignature extends MethodSpecifierChildNode {
    public FacetScriptASTMethodSignature() {
        super(206);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) facetScriptNode;
        aSTRenameFilterParameter.setMethodSpecifier(super.methodSpecifier);
        aSTRenameFilterParameter.setParameterAnnotations(super.parameterAnnotations);
        aSTRenameFilterParameter.setArgsPattern(super.argsPattern);
    }

    public void setPlusSignatureClasses() {
        ((ASTRenameFilterParameter) this.jjtGetParent()).setPlusSignatureClasses();
    }
}
