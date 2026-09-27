package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public class ASTPrintMappingOption extends ProGuardOptionNode {
    public ASTPrintMappingOption() {
        super(38);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        if (this.jjtGetNumChildren() > 0) {
            String string = ((ASTQuote122Clause) this.jjtGetChild(0)).getValue();
            proGuardConfigTranslator.setPrintMapping(string);
        } else {
            proGuardConfigTranslator.setPrintMapping("ChangeLog.txt");
        }
    }

    @Override
    public String getOptionName() {
        return "-printmapping";
    }
}
