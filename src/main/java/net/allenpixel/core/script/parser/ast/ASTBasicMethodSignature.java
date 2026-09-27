package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;

import java.io.IOException;

public class ASTBasicMethodSignature extends MethodSpecifierChildNode {
    public ASTBasicMethodSignature() {
        super(205);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTMemberSpecifier aSTMemberSpecifier = (ASTMemberSpecifier) facetScriptNode;
        aSTMemberSpecifier.setMethodSpecifier(super.methodSpecifier);
        aSTMemberSpecifier.setParameterAnnotations(super.parameterAnnotations);
        aSTMemberSpecifier.setMethodArgsPattern(super.argsPattern);
    }
}
