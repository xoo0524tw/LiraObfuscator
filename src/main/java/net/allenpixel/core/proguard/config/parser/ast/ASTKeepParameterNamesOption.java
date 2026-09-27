package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTKeepParameterNamesOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-keepparameternames";

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setKeepParameterNames();
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    public ASTKeepParameterNamesOption() {
        super(49);
    }
}
