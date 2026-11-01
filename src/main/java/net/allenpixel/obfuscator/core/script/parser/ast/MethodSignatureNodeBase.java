package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.obfuscator.exclude.MethodArgsPattern;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

public abstract class MethodSignatureNodeBase extends LiraScriptSimpleNode {
    public MethodArgsPattern argsPattern;
    public ASTComplexAnnotationSpecifier[] parameterAnnotations;

    public MethodSignatureNodeBase(int ba) {
        super(ba);
    }

    public final void setParameterAnnotations(ASTComplexAnnotationSpecifier[] aSTComplexAnnotationSpecifiers) {
        this.parameterAnnotations = aSTComplexAnnotationSpecifiers;
    }

    public final void setArgsPattern(MethodArgsPattern methodArgsPattern1) {
        this.argsPattern = methodArgsPattern1;
    }
}
