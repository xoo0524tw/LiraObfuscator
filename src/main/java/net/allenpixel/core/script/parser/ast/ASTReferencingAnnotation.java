package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTReferencingAnnotation extends FacetScriptSimpleNode implements TypeTextHolder {
    public String annotationTypeName;

    @Override
    public void setTypeText(Object object) {
        this.annotationTypeName = (String) object;
    }

    public ASTReferencingAnnotation() {
        super(179);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        this.jjtGetNumChildren();
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) object;
        if (this.annotationTypeName != null) {
            aSTRenameFilterParameter.setReferencingAnnotation(this.annotationTypeName);
        }
    }
}
