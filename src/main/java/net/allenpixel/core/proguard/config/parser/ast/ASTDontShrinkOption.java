package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontShrinkOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontshrink";

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setDontShrink();
    }

    public ASTDontShrinkOption() {
        super(22);
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }
}
