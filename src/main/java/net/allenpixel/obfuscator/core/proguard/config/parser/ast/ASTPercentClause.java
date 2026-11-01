package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTPercentClause extends ProGuardValueNode {
    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ((ASTProduction3) this.jjtGetParent()).addArgumentType(this.getValue());
    }

    public ASTPercentClause() {
        super(84);
    }
}
