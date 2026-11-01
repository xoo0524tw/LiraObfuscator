package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.AnnotationSpecifierHolder;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTMethodParameter extends LiraScriptSimpleNode implements TypeTextHolder, AnnotationSpecifierHolder {
    public ASTComplexAnnotationSpecifier annotationSpecifier;
    public String typeName;

    public ASTMethodParameter() {
        super(214);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        LiraScriptASTMethodArguments liraScriptASTMethodArguments = (LiraScriptASTMethodArguments) liraScriptNode;
        liraScriptASTMethodArguments.setTypeText(this.typeName);
        liraScriptASTMethodArguments.addArgumentAnnotation(this.annotationSpecifier);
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
