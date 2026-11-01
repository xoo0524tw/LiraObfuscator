package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigNode;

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
    public final void translate(Object object, Object object1) throws LiraException, IOException {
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
