package net.allenpixel.core.obfuscator.exclude;

import net.allenpixel.core.script.parser.ast.ASTComplexFieldSpecifier;

public interface MemberSpecifierHandler {
    void setFieldSpecifier(ASTComplexFieldSpecifier aSTComplexFieldSpecifier);

    void setFieldType(String string);
}
