package net.allenpixel.core.proguard.mapping.parser.ast;

import net.allenpixel.core.proguard.ProGuardMappingNameHolder;
import net.allenpixel.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingNode;
import net.allenpixel.core.proguard.mapping.parser.ProGuardMappingSimpleNode;

public class ProGuardMappingASTNewFieldName extends ProGuardMappingSimpleNode implements ProGuardMappingNameHolder {
    public String newFieldName;

    public ProGuardMappingASTNewFieldName() {
        super(8);
    }

    @Override
    public void acceptName(Object object) {
        this.newFieldName = (String) object;
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
        ((ProGuardMappingASTFieldNameChange) proGuardMappingNode).setNewName(this.newFieldName);
    }
}
