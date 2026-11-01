package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTAllowShrinkingClause extends ProGuardValueNode {
    public ASTAllowShrinkingClause() {
        super(15);
    }

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
        ((ProGuardKeepOptionBase) this.jjtGetParent()).addItem(this.getValue());
    }
}
