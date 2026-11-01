package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTPrintStatement extends SummarizingStatementNode {
    public String message;
    private static final String STATEMENT_NAME = "print";

    public ASTPrintStatement() {
        super(82);
    }

    @Override
    public String getStatementName() {
        return STATEMENT_NAME;
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        PrintWriter printWriter = ((ScriptEnvironment) object).getLogWriter();
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " " + this.message;
        printWriter.println(string);
        System.out.println(string);
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetNumChildren();
        LiraScriptASTStringLiteral liraScriptASTStringLiteral = (LiraScriptASTStringLiteral) this.jjtGetChild(0);
        int messageCount = scriptEnvironment1.getMessageCount();
        int warningCount = scriptEnvironment1.getWarningCount();
        int errorCount = scriptEnvironment1.getErrorCount();
        liraScriptASTStringLiteral.execute(this, scriptEnvironment1);
        this.message = liraScriptASTStringLiteral.getValue();
        Integer integer1 = errorCount;
        Integer integer = warningCount;
        this.executeStatement(scriptEnvironment1, messageCount, integer, integer1);
    }
}
