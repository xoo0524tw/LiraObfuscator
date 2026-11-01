package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTMethodParameterObfuscationIncludeStatement extends ASTMethodParameterChangesIncludeStatement {
    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        int ba = (Integer) object1;
        int bb = (Integer) object3;
        int bc = (Integer) object2;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        scriptEnvironment1.addParamObfuscationIncludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, ba, bc, bb, "while executing");
    }

    @Override
    public String getStatementName() {
        return "methodParameterObfuscationInclude";
    }

    public ASTMethodParameterObfuscationIncludeStatement() {
        super(39);
    }

    @Override
    public void printStartMessage(Object object) {
        PrintWriter printWriter = ((ScriptEnvironment) object).getLogWriter();
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " Setting method parameter obfuscation inclusions...";
        printWriter.println(string);
        System.out.println(string);
    }
}
