package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.obfuscator.exclude.MemberSpecCollector;

public abstract class MethodSpecifierChildNode extends MethodSignatureNodeBase {
    public ASTComplexMethodSpecifier methodSpecifier;

    public MethodSpecifierChildNode(int ba) {
        super(ba);
    }

    public void addThrownException(String string) {
        ((MemberSpecCollector) this.jjtGetParent()).addParameterType(string);
    }

    public void setMethodSpecifier(ASTComplexMethodSpecifier aSTComplexMethodSpecifier) {
        this.methodSpecifier = aSTComplexMethodSpecifier;
    }
}
