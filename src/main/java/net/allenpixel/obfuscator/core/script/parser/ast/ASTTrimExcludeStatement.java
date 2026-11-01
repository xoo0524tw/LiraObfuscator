package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.config.HiddenOptionFlags;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.LiraScriptTokenMgrError;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptParseException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptParser;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;

public class ASTTrimExcludeStatement extends ParameterListStatement {
    public static ParameterListStatement parseDefaultTrimExclude(String string, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        BufferedReader bufferedReader = new BufferedReader(new StringReader(string));

        try {
            LiraScriptParser liraScriptParser = new LiraScriptParser(bufferedReader);
            LiraScriptSimpleNode liraScriptSimpleNode = liraScriptParser.DefaultTrimExcludeInput();
            liraScriptSimpleNode.execute(null, scriptEnvironment1);
            return ((ASTDefaultTrimExcludeInput) liraScriptSimpleNode).getParameterListStatement();
        } catch (LiraScriptParseException liraScriptParseException) {
            throw new LiraProcessingException(liraScriptParseException.toString());
        } catch (LiraScriptTokenMgrError liraScriptTokenMgrError) {
            throw new LiraProcessingException(liraScriptTokenMgrError.toString());
        }
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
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
            String string = LiraStringUtils.pad("", 76, ba, 32);
            StringBuffer stringBuffer = new StringBuffer(100);
            stringBuffer.append(HiddenOptionFlags.LINE_SEPARATOR + LiraStringUtils.pad("trimExclude", 76, ba, 32));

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
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " Setting trim exclusions...";
        scriptEnvironment1.getLogWriter().println(string);
        System.out.println(string);
    }

    public ASTTrimExcludeStatement() {
        super(29);
    }
}
