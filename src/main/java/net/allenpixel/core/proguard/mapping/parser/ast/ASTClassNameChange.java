package net.allenpixel.core.proguard.mapping.parser.ast;

import net.allenpixel.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingNode;

public class ASTClassNameChange extends ProGuardNameChangeNode {
    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
    }

    public ASTClassNameChange() {
        super(2);
    }
}
