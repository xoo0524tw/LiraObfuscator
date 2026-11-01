package net.allenpixel.obfuscator.core.proguard.mapping.parser.ast;

import net.allenpixel.obfuscator.core.proguard.ProGuardMappingNameHolder;
import net.allenpixel.obfuscator.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingNode;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingSimpleNode;

public class ProGuardMappingASTNewClassName extends ProGuardMappingSimpleNode implements ProGuardMappingNameHolder {
    public String newClassName;

    @Override
    public void acceptName(Object object) {
        this.newClassName = (String) object;
    }

    public ProGuardMappingASTNewClassName() {
        super(6);
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
        ((ASTClassNameChange) proGuardMappingNode).setNewName(this.newClassName);
    }
}
