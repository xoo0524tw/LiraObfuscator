package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTIgnoreWarningsOption extends ProGuardOptionNode {
    @Override
    public String getOptionName() {
        return "-ignorewarnings";
    }

    public ASTIgnoreWarningsOption() {
        super(61);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).addIgnoreMissingReference("*.* +");
    }
}
