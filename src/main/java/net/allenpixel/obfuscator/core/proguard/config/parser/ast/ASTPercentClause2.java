package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTPercentClause2 extends ProGuardValueNode {
    public ASTPercentClause2() {
        super(85);
    }

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ((ASTProduction1) this.jjtGetParent()).setFieldType(this.getValue());
    }
}
