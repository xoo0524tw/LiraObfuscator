package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTPercentClause extends ProGuardValueNode {
    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ((ASTProduction3) this.jjtGetParent()).addArgumentType(this.getValue());
    }

    public ASTPercentClause() {
        super(84);
    }
}
