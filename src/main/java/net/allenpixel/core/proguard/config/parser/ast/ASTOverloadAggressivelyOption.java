package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTOverloadAggressivelyOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-overloadaggressively";

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    public ASTOverloadAggressivelyOption() {
        super(42);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setOverloadAggressively();
    }
}
