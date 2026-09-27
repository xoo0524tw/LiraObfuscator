package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontusemixedcaseclassnamesOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontusemixedcaseclassnames";

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setDontUseMixedCaseClassNames();
    }

    public ASTDontusemixedcaseclassnamesOption() {
        super(44);
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }
}
