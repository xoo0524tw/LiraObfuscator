package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.NegatableClause;
import net.allenpixel.obfuscator.core.proguard.ProGuardModifierReceiver;

import java.io.IOException;

public class ASTPublicClause extends ProGuardValueNode implements NegatableClause {
    public boolean negated;

    @Override
    public void translate(Object object, Object object1) throws LiraException, IOException {
        ((ProGuardModifierReceiver) this.jjtGetParent()).addModifier((this.negated ? "!" : "") + this.getValue());
    }

    @Override
    public void setNegated() {
        this.negated = true;
    }

    public ASTPublicClause() {
        super(94);
    }
}
