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

public class ASTTrimExcludeStatement extends ParameterListStatement {
    public static ParameterListStatement parseDefaultTrimExclude(String string, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        BufferedReader bufferedReader = new BufferedReader(new StringReader(string));

        try {
            FacetScriptParser facetScriptParser = new FacetScriptParser(bufferedReader);
            FacetScriptSimpleNode facetScriptSimpleNode = facetScriptParser.DefaultTrimExcludeInput();
            facetScriptSimpleNode.execute(null, scriptEnvironment1);
            return ((ASTDefaultTrimExcludeInput) facetScriptSimpleNode).getParameterListStatement();
        } catch (FacetScriptParseException facetScriptParseException) {
            throw new FacetProcessingException(facetScriptParseException.toString());
        } catch (FacetScriptTokenMgrError facetScriptTokenMgrError) {
            throw new FacetProcessingException(facetScriptTokenMgrError.toString());
        }
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        int bb = (Integer) object1;
        int ba = (Integer) object3;
        int bc = (Integer) object2;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        scriptEnvironment1.addTrimExcludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, bb, bc, ba, "while executing");
    }

    public static String formatTrimExcludeStatement(List list1, int ba) {
        int bb = list1.size();
        if (bb > 0) {
            String string = FacetStringUtils.pad("", 76, ba, 32);
            StringBuffer stringBuffer = new StringBuffer(100);
            stringBuffer.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("trimExclude", 76, ba, 32));

            for (int i = 0; i < bb; i++) {
                String string1 = (String) list1.get(i);
                if (i > 0) {
                    stringBuffer.append(string);
                }

                stringBuffer.append(string1);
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

    @Override
    public String getStatementName() {
        return "trimExclude";
    }

    @Override
    public void printStartMessage(Object object) {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Setting trim exclusions...";
        scriptEnvironment1.getLogWriter().println(string);
        System.out.println(string);
    }

    public ASTTrimExcludeStatement() {
        super(29);
    }
}
