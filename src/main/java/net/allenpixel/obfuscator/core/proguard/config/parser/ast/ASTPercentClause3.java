package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTPercentClause3 extends ProGuardValueNode {
    @Override
    public void translate(Object object1, Object object) throws LiraException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        ((ASTLparenClause) this.jjtGetParent()).setReturnType(this.getValue());
        if (!this.getValue().equals("***")) {
            proGuardConfigTranslator.logWarning("Method return types other than '***' are not supported in a method specification : '" + this.getValue() + "'");
        }
    }

    public ASTPercentClause3() {
        super(87);
    }
}
