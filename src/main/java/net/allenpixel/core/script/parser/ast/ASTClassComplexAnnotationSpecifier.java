package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTClassComplexAnnotationSpecifier extends FacetScriptSimpleNode {
    public ASTClassComplexAnnotationSpecifier() {
        super(171);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        FacetScriptNode facetScriptNode1 = this.jjtGetChild(0);
        facetScriptNode1.execute(this, scriptEnvironment1);
        if (super.parent instanceof ASTRenameFilterParameter) {
            ((ASTRenameFilterParameter) facetScriptNode).setClassAnnotation((ASTComplexAnnotationSpecifier) facetScriptNode1);
        }
    }
}
