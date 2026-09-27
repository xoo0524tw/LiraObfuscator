package net.allenpixel.core.proguard.mapping.parser.ast;

import net.allenpixel.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingNode;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingSimpleNode;

public class ProGuardMappingASTInput extends ProGuardMappingSimpleNode {
    public ProGuardMappingASTInput() {
        super(0);
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
    }
}
