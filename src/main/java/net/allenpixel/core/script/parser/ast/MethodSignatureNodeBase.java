package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.obfuscator.exclude.MethodArgsPattern;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

public abstract class MethodSignatureNodeBase extends FacetScriptSimpleNode {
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
