package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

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
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).setDontObfuscate();
    }
}
