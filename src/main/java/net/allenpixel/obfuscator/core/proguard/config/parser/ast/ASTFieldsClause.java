package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardNameReceiver;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTFieldsClause extends ProGuardConfigSimpleNode {
    public ASTFieldsClause() {
        super(91);
    }

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ((ProGuardNameReceiver) this.jjtGetParent()).setName("*");
    }
}
