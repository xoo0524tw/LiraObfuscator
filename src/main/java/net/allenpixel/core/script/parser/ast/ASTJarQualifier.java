package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTJarQualifier extends FacetScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        this.jjtGetNumChildren();
        String string = ((FacetScriptASTStringLiteral) this.jjtGetChild(0)).getValue();
        ((ASTRenameFilterParameter) object).setArchivePathPattern(string);
    }

    public ASTJarQualifier() {
        super(188);
    }
}
