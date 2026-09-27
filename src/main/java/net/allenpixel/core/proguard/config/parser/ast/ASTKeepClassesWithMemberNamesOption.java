package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTKeepClassesWithMemberNamesOption extends ProGuardKeepOptionBase {
    public ASTKeepClassesWithMemberNamesOption() {
        super(20);
    }

    @Override
    public boolean requiresMatchingMembers() {
        return true;
    }

    @Override
    public final void translate(Object object, Object object1) throws FacetException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        this.addItem("allowshrinking");
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
    }

    @Override
    public boolean appliesToClass() {
        return true;
    }

    @Override
    public String getOptionName() {
        return "-keepclasseswithmembernames";
    }
}
