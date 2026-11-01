package net.allenpixel.obfuscator.core.proguard.mapping.parser.ast;

import net.allenpixel.obfuscator.core.proguard.ProGuardMappingNameSetter;
import net.allenpixel.obfuscator.core.proguard.ProGuardMappingTranslator;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingNode;
import net.allenpixel.obfuscator.core.proguard.mapping.parser.ProGuardMappingSimpleNode;

import java.util.ArrayList;
import java.util.List;

public class ProGuardMappingASTQualifiedType extends ProGuardMappingSimpleNode {
    public int arrayDimensions;
    public List nameParts = new ArrayList();
    private static String arraySuffix;
    private static long separatorCharCode;

    public void addNamePart(Object object) {
        this.nameParts.add(object);
    }

    @Override
    public void translate(Object object, ProGuardMappingTranslator proGuardMappingTranslator) {
        ProGuardMappingNode proGuardMappingNode = (ProGuardMappingNode) object;
        super.translate(proGuardMappingNode, proGuardMappingTranslator);
        ProGuardMappingNameSetter proGuardMappingNameSetter = (ProGuardMappingNameSetter) proGuardMappingNode;
        StringBuilder stringBuilder = new StringBuilder();
        int ba = this.nameParts.size();

        for (int i = 0; i < ba; i++) {
            String string = (String) this.nameParts.get(i);
            stringBuilder.append(string);
            if (i < ba - 1) {
                stringBuilder.append((char) ((int) separatorCharCode));
            }
        }

        for (int i = 0; i < this.arrayDimensions; i++) {
            stringBuilder.append(arraySuffix);
        }

        proGuardMappingNameSetter.acceptTypeName(stringBuilder.toString());
    }

    public void incrementArrayDimensions() {
        this.arrayDimensions++;
    }

    public ProGuardMappingASTQualifiedType() {
        super(13);
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void staticInit() {
        arraySuffix = "[]";
        separatorCharCode = 2516668711662780462L;
    }
}
