package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class FacetScriptASTExtendsClause extends FacetScriptSimpleNode implements TypeTextHolder {
    public String superclassName;

    public FacetScriptASTExtendsClause() {
        super(153);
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
        if (this.superclassName != null) {
            aSTRenameFilterParameter.setExtendsClassName(this.superclassName);
        }

        if (ba > 1) {
            for (int i = 0; i < ba; i++) {
                FacetScriptNode facetScriptNode1 = this.jjtGetChild(i);
                if (facetScriptNode1 instanceof ASTComplexAnnotationSpecifier) {
                    aSTRenameFilterParameter.setExtendsAnnotation((ASTComplexAnnotationSpecifier) facetScriptNode1);
                }
            }
        }
    }

    @Override
    public void setTypeText(Object object) {
        this.superclassName = (String) object;
    }
}
