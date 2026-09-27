package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontOptimizeOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontoptimize";

    public ASTDontOptimizeOption() {
        super(25);
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setDontOptimize();
    }
}
