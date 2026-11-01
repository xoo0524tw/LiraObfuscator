package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTProduction8 extends ProGuardConfigSimpleNode {
    public ProGuardConfigOptionBase getPreviousOption() {
        return ((ASTBomClause) this.jjtGetParent()).getLastOption();
    }

    @Override
    public void translate(Object object1, Object object) throws LiraException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        ((ProGuardConfigOptionBase) this.jjtGetChild(0)).translate(this, proGuardConfigTranslator);
    }

    public ASTProduction8() {
        super(1);
    }
}
