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
import java.io.PrintWriter;
import java.io.StringReader;
import java.util.List;

public class ASTExcludeStatement extends ParameterListStatement {
    public static ParameterListStatement parseDefaultExcludes(String string, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        BufferedReader bufferedReader = new BufferedReader(new StringReader(string));

        try {
            FacetScriptParser facetScriptParser = new FacetScriptParser(bufferedReader);
            FacetScriptSimpleNode facetScriptSimpleNode = facetScriptParser.DefaultExcludeInput();
            facetScriptSimpleNode.execute(null, scriptEnvironment1);
            return ((ASTDefaultExcludeInput) facetScriptSimpleNode).getParameterListStatement();
        } catch (FacetScriptParseException facetScriptParseException) {
            throw new FacetProcessingException(facetScriptParseException.toString());
        } catch (FacetScriptTokenMgrError facetScriptTokenMgrError) {
            throw new FacetProcessingException(facetScriptTokenMgrError.toString());
        }
    }

    @Override
    public void printStartMessage(Object object) {
        PrintWriter printWriter = ((ScriptEnvironment) object).getLogWriter();
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Setting exclusions...";
        printWriter.println(string);
        System.out.println(string);
    }

    public static String formatExcludeStatement(List list1, int ba) {
        int bb = list1.size();
        if (bb > 0) {
            String string = FacetStringUtils.pad("", 76, ba, 32);
            StringBuffer stringBuffer = new StringBuffer(100);
            stringBuffer.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("exclude", 76, ba, 32));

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
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        int bc = (Integer) object3;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int bb = (Integer) object2;
        int ba = (Integer) object1;
        scriptEnvironment1.addExcludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, ba, bb, bc, "while executing");
    }

    public ASTExcludeStatement() {
        super(14);
    }

    @Override
    public String getStatementName() {
        return "exclude";
    }
}
