package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.NegatableClause;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTBangClause extends ProGuardConfigSimpleNode {
    @Override
    public final void translate(Object object, Object object1) throws LiraException, IOException {
        ((NegatableClause) this.jjtGetParent()).setNegated();
    }

    public ASTBangClause() {
        super(79);
    }
}
