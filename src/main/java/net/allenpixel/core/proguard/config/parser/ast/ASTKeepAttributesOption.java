package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.ProGuardWildcardConverter;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class ASTKeepAttributesOption extends ProGuardOptionNode {
    public List attributeNames = new ArrayList();

    @Override
    public String getOptionName() {
        return "-keepattributes";
    }

    public ASTKeepAttributesOption() {
        super(48);
    }

    public void addAttributeName(Object object) {
        this.attributeNames.add(object);
    }

    @Override
    public void translateOption(Object object) throws FacetException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        Iterator iterator = this.attributeNames.iterator();

        while (iterator.hasNext()) {
            String string = (String) iterator.next();
            if (string.charAt(0) == '!') {
                proGuardConfigTranslator.logWarning("Negated attribute in ProGuard not supported : '" + string + "'");
            } else {
                string = ProGuardWildcardConverter.collapseWildcards(string);
                string = FacetStringUtils.replaceAll(string, "?", "[a-zA-Z]");
                string = FacetStringUtils.replaceAll(string, "*", "[a-zA-Z]*");
                proGuardConfigTranslator.addKeepAttributePattern(string);
            }
        }
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void staticInit() {
    }
}
