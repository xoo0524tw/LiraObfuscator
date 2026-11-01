package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTObfuscateExceptionsUnexcludeStatement extends ParameterListStatement {
    public ASTObfuscateExceptionsUnexcludeStatement() {
        super(19);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        int bb = (Integer) object2;
        int ba = (Integer) object3;
        int bc = (Integer) object1;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        scriptEnvironment1.addObfuscateExceptionsUnexcludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, bc, bb, ba, "while executing");
    }

    @Override
    public String getStatementName() {
        return "obfuscateExceptionsUnexclude";
    }

    @Override
    public void printStartMessage(Object object) {
        PrintWriter printWriter = ((ScriptEnvironment) object).getLogWriter();
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " Setting exception obfuscation unexclusions...";
        printWriter.println(string);
        System.out.println(string);
    }
}
