package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTIncludeOption extends ProGuardOptionNode {
    @Override
    public void translateOption(Object object) throws FacetException, IOException {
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
