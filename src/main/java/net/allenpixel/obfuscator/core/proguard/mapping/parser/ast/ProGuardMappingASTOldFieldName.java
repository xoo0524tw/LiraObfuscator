package net.allenpixel.obfuscator.core.proguard.mapping.parser.ast;

import net.allenpixel.obfuscator.core.proguard.ProGuardMappingNameHolder;
import net.allenpixel.obfuscator.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingNode;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingSimpleNode;

public class ProGuardMappingASTOldFieldName extends ProGuardMappingSimpleNode implements ProGuardMappingNameHolder {
    public String oldFieldName;

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
        ((ProGuardMappingASTFieldNameChange) proGuardMappingNode).setOldName(this.oldFieldName);
    }

    public ProGuardMappingASTOldFieldName() {
        super(7);
    }

    @Override
    public void acceptName(Object object) {
        this.oldFieldName = (String) object;
    }
}
