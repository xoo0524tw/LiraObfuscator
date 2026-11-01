package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.NegatableClause;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTInterfaceClause extends ProGuardValueNode implements NegatableClause {
    public boolean negated;

    public ASTInterfaceClause() {
        super(93);
    }

    @Override
    public void setNegated() {
        this.negated = true;
    }

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
        ASTLbraceClause aSTLbraceClause = (ASTLbraceClause) this.jjtGetParent();
        String string = this.getValue();
        if (string.equals("interface") || string.equals("enum")) {
            aSTLbraceClause.addModifier((this.negated ? "!" : "") + string);
        } else if (string.equals("@interface")) {
            aSTLbraceClause.addModifier((this.negated ? "!" : "") + "annotation");
        } else if (this.negated) {
            proGuardConfigTranslator.logWarning("'!" + this.getValue() + "' is not directly supported");
        }
    }
}
