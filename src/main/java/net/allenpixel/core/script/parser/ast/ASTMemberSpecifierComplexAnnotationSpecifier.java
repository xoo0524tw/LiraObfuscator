package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTMemberSpecifierComplexAnnotationSpecifier extends FacetScriptSimpleNode {
    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        FacetScriptNode facetScriptNode = this.jjtGetChild(0);
        facetScriptNode.execute(this, scriptEnvironment1);
        if (super.parent instanceof ASTMemberSpecifier) {
            ((ASTMemberSpecifier) super.parent).setAnnotationSpecifier((ASTComplexAnnotationSpecifier) facetScriptNode);
        }
    }

    public ASTMemberSpecifierComplexAnnotationSpecifier() {
        super(173);
    }
}
