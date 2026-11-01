package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.TwoKeyMap;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface XmlContentHandler {
    void analyzeProcessingInstruction(Object object);

    void finishAnalysis(Object object, Object object1) throws LiraException, IOException;

    void analyzeCharacterData(String string, String string1, Map map1, Object object) throws LiraException, IOException;

    void rewriteCharacterData(String string, String string1, List list1) throws XmlContentException, IOException;

    void rewriteProcessingInstruction(Object object, List list1);

    boolean shouldFlushOutput();

    void analyzeStartTag(XmlElementNode xmlElementNode, Map map1, Map map2, Map map3, TwoKeyMap twoKeyMap) throws LiraException, IOException;

    void analyzeEmptyElementTag(XmlElementNode xmlElementNode, Map map1, Map map2, Map map3, TwoKeyMap twoKeyMap) throws LiraException, IOException;

    void rewriteStartTag(XmlElementNode xmlElementNode, List list1) throws LiraException, IOException;

    void rewriteEmptyElementTag(Object object, List list1) throws LiraException, IOException;

    void beforeFlushOutput() throws LiraException, IOException;

    void handleEndTag(String string, List list1);
}
