package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTSingleObfuscateReferencesIncludeInput extends FacetScriptSimpleNode {
    public ASTSingleObfuscateReferencesIncludeInput() {
        super(51);
    }

    public ParameterListStatement getParameterList() {
        return this.jjtGetNumChildren() > 0 ? (ParameterListStatement) this.jjtGetChild(0) : null;
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }
    }
}
