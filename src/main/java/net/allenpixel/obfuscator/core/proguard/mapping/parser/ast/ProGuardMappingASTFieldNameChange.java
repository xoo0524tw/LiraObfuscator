package net.allenpixel.obfuscator.core.proguard.mapping.parser.ast;

import net.allenpixel.obfuscator.core.proguard.ProGuardMappingNameSetter;
import net.allenpixel.obfuscator.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.obfuscator.core.proguard.ProGuardMemberChangeApplier;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingNode;

public class ProGuardMappingASTFieldNameChange extends ProGuardNameChangeNode implements ProGuardMappingNameSetter, ProGuardMemberChangeApplier {
    public String fieldType;

    public ProGuardMappingASTFieldNameChange() {
        super(3);
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
    }

    @Override
    public void acceptTypeName(Object object) {
        this.fieldType = (String) object;
    }

    @Override
    public void applyMemberChange(String string, ProGuardMappingTranslator proGuardMappingTranslator) {
        proGuardMappingTranslator.addFieldMapping(string, this.fieldType, super.oldName, super.newName);
    }
}
