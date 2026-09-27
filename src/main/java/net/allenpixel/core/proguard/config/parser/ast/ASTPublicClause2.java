package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.NegatableClause;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.ProGuardModifierReceiver;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTPublicClause2 extends ProGuardValueNode implements NegatableClause {
    public boolean negated;

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
        ((ProGuardModifierReceiver) this.jjtGetParent()).addModifier((this.negated ? "!" : "") + this.getValue());
    }

    @Override
    public void setNegated() {
        this.negated = true;
    }

    public ASTPublicClause2() {
        super(95);
    }
}
