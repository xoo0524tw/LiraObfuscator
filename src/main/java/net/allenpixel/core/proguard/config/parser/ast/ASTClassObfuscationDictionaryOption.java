package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTClassObfuscationDictionaryOption extends ProGuardOptionNode {
    private static final String OPTION_NAME = "-classobfuscationdictionary";

    public ASTClassObfuscationDictionaryOption() {
        super(40);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        if (this.jjtGetNumChildren() > 0) {
            String string = ((ASTQuote122Clause) this.jjtGetChild(0)).getValue();
            proGuardConfigTranslator.setClassObfuscationDictionary(string);
        }
    }

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }
}
