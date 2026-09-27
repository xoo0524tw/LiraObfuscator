package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.NegatableClause;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTBangClause extends ProGuardConfigSimpleNode {
    @Override
    public final void translate(Object object, Object object1) throws FacetException, IOException {
        ((NegatableClause) this.jjtGetParent()).setNegated();
    }

    public ASTBangClause() {
        super(79);
    }
}
