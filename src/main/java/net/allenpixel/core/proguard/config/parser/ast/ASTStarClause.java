package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardNameReceiver;

import java.io.IOException;

public class ASTStarClause extends ProGuardValueNode {
    public ASTStarClause() {
        super(90);
    }

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ((ProGuardNameReceiver) this.jjtGetParent()).setName(this.getValue());
    }
}
