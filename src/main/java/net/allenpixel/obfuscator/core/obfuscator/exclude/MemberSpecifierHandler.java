package net.allenpixel.obfuscator.core.obfuscator.exclude;

import net.allenpixel.obfuscator.core.script.parser.ast.ASTComplexFieldSpecifier;

public interface MemberSpecifierHandler {
    void setFieldSpecifier(ASTComplexFieldSpecifier aSTComplexFieldSpecifier);

    void setFieldType(String string);
}
