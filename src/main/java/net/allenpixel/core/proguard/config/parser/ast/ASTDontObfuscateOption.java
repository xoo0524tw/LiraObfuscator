package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontObfuscateOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontobfuscate";

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    public ASTDontObfuscateOption() {
        super(36);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).setDontObfuscate();
    }
}
