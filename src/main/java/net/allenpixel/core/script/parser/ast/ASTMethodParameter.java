package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.AnnotationSpecifierHolder;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTMethodParameter extends FacetScriptSimpleNode implements TypeTextHolder, AnnotationSpecifierHolder {
    public ASTComplexAnnotationSpecifier annotationSpecifier;
    public String typeName;

    public ASTMethodParameter() {
        super(214);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        FacetScriptASTMethodArguments facetScriptASTMethodArguments = (FacetScriptASTMethodArguments) facetScriptNode;
        facetScriptASTMethodArguments.setTypeText(this.typeName);
        facetScriptASTMethodArguments.addArgumentAnnotation(this.annotationSpecifier);
    }

    @Override
    public void setAnnotationSpecifier(ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) {
        this.annotationSpecifier = aSTComplexAnnotationSpecifier;
    }

    @Override
    public void setTypeText(Object object) {
        this.typeName = (String) object;
    }
}
