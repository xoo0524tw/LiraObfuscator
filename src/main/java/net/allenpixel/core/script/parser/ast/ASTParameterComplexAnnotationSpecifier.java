package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTParameterComplexAnnotationSpecifier extends FacetScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = this.jjtGetChild(0);
        facetScriptNode.execute(this, scriptEnvironment1);
        ((ASTMethodParameter) object).setAnnotationSpecifier((ASTComplexAnnotationSpecifier) facetScriptNode);
    }

    public ASTParameterComplexAnnotationSpecifier() {
        super(174);
    }
}
