package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.FacetScriptNode;

import java.io.IOException;

public class ASTUnSkipArchivePath extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        if (this.jjtGetNumChildren() == 1) {
            FacetScriptNode facetScriptNode = this.jjtGetChild(0);
            if (facetScriptNode instanceof FacetScriptASTStringLiteral) {
                FacetScriptASTStringLiteral facetScriptASTStringLiteral = (FacetScriptASTStringLiteral) facetScriptNode;
                this.value = facetScriptASTStringLiteral.getValue();
            }
        }
    }

    public ASTUnSkipArchivePath() {
        super(5);
    }
}
