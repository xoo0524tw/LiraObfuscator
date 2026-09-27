package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTPercentClause4 extends ProGuardValueNode {
    @Override
    public final void translate(Object object1, Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).logWarning("Invalid syntax. Field type '" + this.getValue() + "' appears with '<fields>'. Field type ignored.");
    }

    public ASTPercentClause4() {
        super(86);
    }
}
