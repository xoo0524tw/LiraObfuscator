package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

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
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).setDontOptimize();
    }
}
