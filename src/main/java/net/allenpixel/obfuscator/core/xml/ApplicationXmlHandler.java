package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassMemberLookup;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassResolver;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.log.MessageReporter;
import net.allenpixel.obfuscator.core.util.EnumerableMap;
import net.allenpixel.obfuscator.core.util.ReadOnlyMultiMap;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public class ApplicationXmlHandler extends XmlConfigFileHandler {
    @Override
    public void analyzeCharacterData(String string, String string1, Map map1, Object object) throws LiraException, IOException {
        if (string1 == null) {
            throw new XmlContentException("Character data outside of tag : '" + LiraStringUtils.escapeJavaString(string) + "' (2a)");
        }

        String string2 = "reference in '" + super.resourceName + "' by '" + string1 + "' tag";
        if (!string1.equals("small-icon") && !string1.equals("large-icon") && !string1.equals("java")) {
            this.addClassNameReferences(string, map1, string2, string1, true);
        }
    }

    @Override
    public void rewriteCharacterData(String string, String string1, List list1) throws XmlContentException, IOException {
        if (string1 == null) {
            throw new XmlContentException("Character data outside of tag : '" + LiraStringUtils.escapeJavaString(string) + "' (2)");
        }

        ResourcePathTranslator resourcePathTranslator1;
        if (!string1.equals("small-icon")) {
            if (!string1.equals("large-icon")) {
                if (!string1.equals("java")) {
                    list1.add(this.updateReferenceValue(string, string1, true));
                    return;
                }

                resourcePathTranslator1 = super.resourcePathTranslator;
            } else {
                resourcePathTranslator1 = super.resourcePathTranslator;
            }
        } else {
            resourcePathTranslator1 = super.resourcePathTranslator;
        }

        String string2 = resourcePathTranslator1.translateResourcePath(string);
        list1.add(string2);
    }

    public ApplicationXmlHandler(
            String string,
            EnumerableMap enumerableMap,
            ReadOnlyMultiMap readOnlyMultiMap,
            ReadOnlyMultiMap readOnlyMultiMap1,
            ResourcePathTranslator resourcePathTranslator1,
            ClassMemberLookup classMemberLookup1,
            ClassResolver classResolver1,
            MessageReporter messageReporter1
    ) {
        super(string, enumerableMap, readOnlyMultiMap, readOnlyMultiMap1, resourcePathTranslator1, classMemberLookup1, classResolver1, messageReporter1);
    }

    public ApplicationXmlHandler(String string, ClassMemberLookup classMemberLookup1, ClassResolver classResolver1, MessageReporter messageReporter1) {
        super(string, classMemberLookup1, classResolver1, messageReporter1);
    }
}
