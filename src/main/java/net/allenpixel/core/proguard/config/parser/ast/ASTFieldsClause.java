package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardNameReceiver;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTFieldsClause extends ProGuardConfigSimpleNode {
    public ASTFieldsClause() {
        super(91);
    }

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ((ProGuardNameReceiver) this.jjtGetParent()).setName("*");
    }
}
