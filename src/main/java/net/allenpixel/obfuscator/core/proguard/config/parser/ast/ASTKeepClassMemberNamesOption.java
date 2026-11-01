package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigNode;

import java.io.IOException;

public class ASTKeepClassMemberNamesOption extends ProGuardKeepOptionBase {
    @Override
    public boolean appliesToClass() {
        return false;
    }

    @Override
    public final void translate(Object object, Object object1) throws LiraException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        this.addItem("allowshrinking");
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
    }

    @Override
    public String getOptionName() {
        return "-keepclassmembernames";
    }

    @Override
    public boolean requiresMatchingMembers() {
        return false;
    }

    public ASTKeepClassMemberNamesOption() {
        super(19);
    }
}
