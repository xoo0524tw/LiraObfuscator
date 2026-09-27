package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTClassInitializationOrder extends FacetScriptSimpleNode implements TypeTextHolder {
    public String precedingClassName;
    public String followingClassName;

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTClassInitializationOrderStatement aSTClassInitializationOrderStatement = (ASTClassInitializationOrderStatement) facetScriptNode;
        aSTClassInitializationOrderStatement.addInitializationOrder(this.precedingClassName, this.followingClassName);
    }

    public ASTClassInitializationOrder() {
        super(84);
    }

    @Override
    public void setTypeText(Object object) {
        String string = (String) object;
        if (this.precedingClassName == null) {
            this.precedingClassName = string;
        } else {
            this.followingClassName = string;
        }
    }
}
