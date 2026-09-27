package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.NegatableClause;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTProduction4 extends ProGuardValueNode implements NegatableClause {
    public boolean negated;

    public ASTProduction4() {
        super(69);
    }

    @Override
    public void setNegated() {
        this.negated = true;
    }

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
        ((ASTKeepAttributesOption) this.jjtGetParent()).addAttributeName((this.negated ? "!" : "") + this.getValue());
    }
}
