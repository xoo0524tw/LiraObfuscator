package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTObfuscationDictionaryOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-obfuscationdictionary";

    @Override
    public void translateOption(Object object) throws LiraException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        if (this.jjtGetNumChildren() > 0) {
            String string = ((ASTQuote122Clause) this.jjtGetChild(0)).getValue();
            proGuardConfigTranslator.setObfuscationDictionary(string);
        }
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    public ASTObfuscationDictionaryOption() {
        super(39);
    }
}
