package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTIgnoreWarningsOption extends ProGuardOptionNode {
    @Override
    public String getOptionName() {
        return "-ignorewarnings";
    }

    public ASTIgnoreWarningsOption() {
        super(61);
    }

    @Override
    public void translateOption(Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).addIgnoreMissingReference("*.* +");
    }
}
