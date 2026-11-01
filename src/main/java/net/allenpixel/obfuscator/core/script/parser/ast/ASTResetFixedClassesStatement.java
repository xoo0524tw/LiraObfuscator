package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTResetFixedClassesStatement extends SummarizingStatementNode {
    public ASTResetFixedClassesStatement() {
        super(74);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        PrintWriter printWriter = scriptEnvironment1.getLogWriter();
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " Resetting fixed classes...";
        printWriter.println(string);
        System.out.println(string);
        scriptEnvironment1.resetFixedClasses();
    }

    @Override
    public String getStatementName() {
        return "resetFixedClasses";
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int warningCount = scriptEnvironment1.getWarningCount();
        Integer integer1 = scriptEnvironment1.getErrorCount();
        Integer integer = scriptEnvironment1.getWarningCount();
        this.executeStatement(scriptEnvironment1, warningCount, integer, integer1);
    }
}
