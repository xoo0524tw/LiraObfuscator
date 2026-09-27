package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTQualifiedClassName extends FacetScriptSimpleNode {
    public StringBuilder nameBuilder = new StringBuilder();

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            FacetScriptNode facetScriptNode1 = this.jjtGetChild(i);
            facetScriptNode1.execute(this, scriptEnvironment1);
            QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) facetScriptNode1;
            this.nameBuilder.append(qualifiedNameMatcher.getSpecText());
        }

        TypeTextHolder typeTextHolder = (TypeTextHolder) facetScriptNode;
        typeTextHolder.setTypeText(this.getInternalName());
    }

    public String getInternalName() {
        return this.nameBuilder.toString().replace('.', '/');
    }

    public ASTQualifiedClassName() {
        super(217);
    }
}
