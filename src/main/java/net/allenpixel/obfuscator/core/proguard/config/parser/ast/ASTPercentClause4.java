package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTPercentClause4 extends ProGuardValueNode {
    @Override
    public final void translate(Object object1, Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).logWarning("Invalid syntax. Field type '" + this.getValue() + "' appears with '<fields>'. Field type ignored.");
    }

    public ASTPercentClause4() {
        super(86);
    }
}
