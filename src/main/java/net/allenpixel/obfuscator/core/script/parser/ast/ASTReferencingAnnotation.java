package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTReferencingAnnotation extends LiraScriptSimpleNode implements TypeTextHolder {
    public String annotationTypeName;

    @Override
    public void setTypeText(Object object) {
        this.annotationTypeName = (String) object;
    }

    public ASTReferencingAnnotation() {
        super(179);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        this.jjtGetNumChildren();
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) object;
        if (this.annotationTypeName != null) {
            aSTRenameFilterParameter.setReferencingAnnotation(this.annotationTypeName);
        }
    }
}
