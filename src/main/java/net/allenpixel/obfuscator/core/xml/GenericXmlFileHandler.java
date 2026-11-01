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

public class GenericXmlFileHandler extends XmlConfigFileHandler {
    public GenericXmlFileHandler(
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

    @Override
    public final void analyzeCharacterData(String string, String string1, Map map1, Object object) throws LiraException, IOException {
        if (string1 == null) {
            throw new XmlContentException("Character data outside of tag : '" + LiraStringUtils.escapeJavaString(string) + "' (5a)");
        }

        String string2 = "reference in '" + super.resourceName + "' by '" + string1 + "' tag";
        this.addClassNameReferences(string, map1, string2, string1, true);
    }

    public GenericXmlFileHandler(String string, ClassMemberLookup classMemberLookup1, ClassResolver classResolver1, MessageReporter messageReporter1) {
        super(string, classMemberLookup1, classResolver1, messageReporter1);
    }

    @Override
    public final void rewriteCharacterData(String string, String string1, List list1) throws XmlContentException, IOException {
        if (string1 == null) {
            throw new XmlContentException("Character data outside of tag : '" + LiraStringUtils.escapeJavaString(string) + "' (5)");
        }

        list1.add(this.updateReferenceValue(string, string1, true));
    }
}
