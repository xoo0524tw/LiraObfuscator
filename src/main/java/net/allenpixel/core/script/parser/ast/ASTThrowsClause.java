package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;
import java.util.Vector;

public class ASTThrowsClause extends FacetScriptSimpleNode implements TypeTextHolder {
    public Vector exceptionTypeNames = new Vector();

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        MethodSpecifierChildNode methodSpecifierChildNode = (MethodSpecifierChildNode) facetScriptNode;
        int bc = 0;
        int bd = 0;

        for (Vector vector = this.exceptionTypeNames; bd < vector.size(); vector = this.exceptionTypeNames) {
            methodSpecifierChildNode.addThrownException((String) this.exceptionTypeNames.elementAt(bc));
            bd = ++bc;
        }
    }

    public ASTThrowsClause() {
        super(155);
    }

    @Override
    public void setTypeText(Object object) {
        this.exceptionTypeNames.addElement(object);
    }
}
