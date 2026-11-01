package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTIncludeOption extends ProGuardOptionNode {
    @Override
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object)
                .logSeriousError_v(
                        "ProGuard command '"
                                + this.getOptionName()
                                + "' should have already been expanded : '"
                                + (this.jjtGetNumChildren() > 0 ? ((ASTQuote122Clause) this.jjtGetChild(0)).getValue() : "")
                                + "'"
                );
    }

    public ASTIncludeOption() {
        super(2);
    }

    @Override
    public String getOptionName() {
        return "-include";
    }
}
