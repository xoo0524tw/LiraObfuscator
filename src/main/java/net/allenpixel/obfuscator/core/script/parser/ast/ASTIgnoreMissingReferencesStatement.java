package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTIgnoreMissingReferencesStatement extends ParameterListStatement {
    @Override
    public String getStatementName() {
        return "ignoreMissingReferences";
    }

    public ASTIgnoreMissingReferencesStatement() {
        super(28);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        int ba = (Integer) object1;
        int bb = (Integer) object3;
        int bc = (Integer) object2;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        scriptEnvironment1.addIgnoreMissingReferencesStatement(this);
        this.printMessageSummary(scriptEnvironment1, ba, bc, bb, "while executing");
    }

    @Override
    public void printStartMessage(Object object) {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        String string = LiraScriptSimpleNode.getTimestampPrefix() + " Setting references to be ignored...";
        scriptEnvironment1.getLogWriter().println(string);
        System.out.println(string);
    }
}
