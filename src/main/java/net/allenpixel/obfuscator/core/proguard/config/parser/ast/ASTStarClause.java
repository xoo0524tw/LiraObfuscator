package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardNameReceiver;

import java.io.IOException;

public class ASTStarClause extends ProGuardValueNode {
    public ASTStarClause() {
        super(90);
    }

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ((ProGuardNameReceiver) this.jjtGetParent()).setName(this.getValue());
    }
}
