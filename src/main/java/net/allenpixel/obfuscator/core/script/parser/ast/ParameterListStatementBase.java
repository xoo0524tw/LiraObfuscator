package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public abstract class ParameterListStatementBase extends SummarizingStatementNode {
    public List parameters = new ArrayList();

    public abstract void printStartMessage(Object object);

    public void processParameters(int ba, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        for (int i = 0; i < ba; i++) {
            LiraScriptNode liraScriptNode = this.jjtGetChild(i);
            this.parameters.add(liraScriptNode);
            liraScriptNode.execute(this, scriptEnvironment1);
        }
    }

    public ParameterListStatementBase(int ba) {
        super(ba);
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int messageCount = scriptEnvironment1.getMessageCount();
        int warningCount = scriptEnvironment1.getWarningCount();
        int errorCount = scriptEnvironment1.getErrorCount();
        this.printStartMessage(scriptEnvironment1);
        int bd = this.jjtGetNumChildren();
        this.processParameters(bd, scriptEnvironment1);
        Integer integer1 = errorCount;
        Integer integer = warningCount;
        this.executeStatement(scriptEnvironment1, messageCount, integer, integer1);
    }
}
