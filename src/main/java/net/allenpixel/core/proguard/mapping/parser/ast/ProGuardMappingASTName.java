package net.allenpixel.core.proguard.mapping.parser.ast;

import net.allenpixel.core.proguard.ProGuardMappingNameHolder;
import net.allenpixel.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingNode;

public class ProGuardMappingASTName extends ProGuardMappingNameNode {
    public ProGuardMappingASTName() {
        super(15);
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
        ((ProGuardMappingNameHolder) proGuardMappingNode).acceptName(super.name);
    }
}
