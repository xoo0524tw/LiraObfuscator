package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontusemixedcaseclassnamesOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontusemixedcaseclassnames";

    @Override
    public void translateOption(Object object) throws LiraException, IOException {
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
