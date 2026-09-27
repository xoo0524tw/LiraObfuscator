package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTAllowShrinkingClause extends ProGuardValueNode {
    public ASTAllowShrinkingClause() {
        super(15);
    }

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
        ((ProGuardKeepOptionBase) this.jjtGetParent()).addItem(this.getValue());
    }
}
