package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTDontPreverifyOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-dontpreverify";

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    @Override
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).setDontPreverify();
    }

    public ASTDontPreverifyOption() {
        super(55);
    }
}
