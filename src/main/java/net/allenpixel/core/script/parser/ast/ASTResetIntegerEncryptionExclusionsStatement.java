package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTResetIntegerEncryptionExclusionsStatement extends SummarizingStatementNode {
    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        PrintWriter printWriter = scriptEnvironment1.getLogWriter();
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Resetting integer constant encryption exclusions...";
        printWriter.println(string);
        System.out.println(string);
        scriptEnvironment1.resetIntegerEncryptionExclusions();
    }

    @Override
    public String getStatementName() {
        return "resetIntegerEncryptionExclusions";
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int messageCount = scriptEnvironment1.getMessageCount();
        Integer integer1 = scriptEnvironment1.getErrorCount();
        Integer integer = scriptEnvironment1.getWarningCount();
        this.executeStatement(scriptEnvironment1, messageCount, integer, integer1);
    }

    public ASTResetIntegerEncryptionExclusionsStatement() {
        super(71);
    }
}
