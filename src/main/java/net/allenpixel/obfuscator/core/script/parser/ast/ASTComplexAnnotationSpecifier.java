package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.AnnotationMatcher;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;

import java.io.IOException;

public class ASTComplexAnnotationSpecifier extends AnnotatedSpecifierNode {
    @Override
    public boolean isLiteralName() {
        AnnotationMatcher annotationMatcher = (AnnotationMatcher) this.jjtGetChild(0);
        return annotationMatcher instanceof ASTAnnotation ? ((ASTAnnotation) annotationMatcher).isLiteralName() : false;
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
    }
}
