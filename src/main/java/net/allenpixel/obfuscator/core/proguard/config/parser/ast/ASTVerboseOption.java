package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTVerboseOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-verbose";

    @Override
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).setVerbose();
    }

    public ASTVerboseOption() {
        super(58);
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }
}
