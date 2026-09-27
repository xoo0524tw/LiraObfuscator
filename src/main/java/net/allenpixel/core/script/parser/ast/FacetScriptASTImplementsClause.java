package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;
import java.util.ArrayList;

public class FacetScriptASTImplementsClause extends FacetScriptSimpleNode implements TypeTextHolder {
    public ArrayList interfaceNames = new ArrayList();

    @Override
    public void setTypeText(Object object) {
        this.interfaceNames.add(object);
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
        int bc = 0;
        int be = 0;

        for (ArrayList arrayList = this.interfaceNames; be < arrayList.size(); arrayList = this.interfaceNames) {
            aSTRenameFilterParameter.addImplementsName((String) this.interfaceNames.get(bc));
            be = ++bc;
        }

        boolean bl = false;

        for (int i = 0; i < ba; i++) {
            FacetScriptNode facetScriptNode1 = this.jjtGetChild(i);
            if (facetScriptNode1 instanceof ASTComplexAnnotationSpecifier) {
                aSTRenameFilterParameter.addImplementsAnnotation((ASTComplexAnnotationSpecifier) facetScriptNode1);
                bl = true;
            } else if (facetScriptNode1 instanceof ASTQualifiedClassName) {
                if (!bl) {
                    aSTRenameFilterParameter.addImplementsAnnotation(null);
                }

                bl = false;
            }
        }
    }

    public FacetScriptASTImplementsClause() {
        super(154);
    }
}
