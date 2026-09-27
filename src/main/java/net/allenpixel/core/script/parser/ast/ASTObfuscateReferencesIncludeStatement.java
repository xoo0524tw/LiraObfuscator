package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.config.HiddenOptionFlags;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.exceptions.FacetProcessingException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.FacetScriptTokenMgrError;
import net.allenpixel.core.script.parser.FacetScriptParseException;
import net.allenpixel.core.script.parser.FacetScriptParser;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;

public class ASTObfuscateReferencesIncludeStatement extends ContainedInStatementBase {
    @Override
    public String getStatementName() {
        return "obfuscateReferencesInclude";
    }

    public ASTObfuscateReferencesIncludeStatement() {
        super(31);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        int bc = (Integer) object1;
        int bb = (Integer) object2;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int ba = (Integer) object3;
        scriptEnvironment1.addObfuscateReferencesIncludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, bc, bb, ba, "while executing");
    }

    @Override
    public void printStartMessage(Object object) {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Setting obfuscate reference inclusions...";
        scriptEnvironment1.getLogWriter().println(string);
        System.out.println(string);
    }

    public static int getKeywordLength() {
        return "obfuscateReferencesInclude".length();
    }

    public static ParameterListStatement parseSingleInclude(String string, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        BufferedReader bufferedReader = new BufferedReader(new StringReader(string));

        try {
            FacetScriptParser facetScriptParser = new FacetScriptParser(bufferedReader);
            FacetScriptSimpleNode facetScriptSimpleNode = facetScriptParser.SingleObfuscateReferencesIncludeInput();
            facetScriptSimpleNode.execute(null, scriptEnvironment1);
            return ((ASTSingleObfuscateReferencesIncludeInput) facetScriptSimpleNode).getParameterList();
        } catch (FacetScriptParseException facetScriptParseException) {
            throw new FacetProcessingException(facetScriptParseException.toString());
        } catch (FacetScriptTokenMgrError facetScriptTokenMgrError) {
            throw new FacetProcessingException(facetScriptTokenMgrError.toString());
        }
    }

    public static String formatIncludeStatement(List list1, int ba) {
        int bb = list1.size();
        if (bb > 0) {
            String string = FacetStringUtils.pad("", 76, ba, 32);
            StringBuffer stringBuffer = new StringBuffer(100);
            stringBuffer.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("obfuscateReferencesInclude", 76, ba, 32));

            for (int i = 0; i < bb; i++) {
                Object object = list1.get(i);
                if (i > 0) {
                    stringBuffer.append(string);
                }

                stringBuffer.append(object.toString());
                if (i < bb - 1) {
                    stringBuffer.append(" and" + HiddenOptionFlags.LINE_SEPARATOR);
                } else {
                    stringBuffer.append(";" + HiddenOptionFlags.LINE_SEPARATOR);
                }
            }

            return stringBuffer.toString();
        } else {
            return null;
        }
    }
}
